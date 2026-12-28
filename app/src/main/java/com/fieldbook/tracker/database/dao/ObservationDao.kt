package com.fieldbook.tracker.database.dao

import android.annotation.SuppressLint
import android.util.Log
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.core.content.contentValuesOf
import com.fieldbook.tracker.brapi.model.FieldBookImage
import com.fieldbook.tracker.database.*
import com.fieldbook.tracker.database.DataHelper.db
import com.fieldbook.tracker.database.Migrator.*
import com.fieldbook.tracker.database.Migrator.Companion.sLocalImageObservationsViewName
import com.fieldbook.tracker.database.Migrator.Companion.sNonImageObservationsViewName
import com.fieldbook.tracker.database.Migrator.Companion.sRemoteImageObservationsViewName
import com.fieldbook.tracker.database.ObservationChangeTracker
import com.fieldbook.tracker.database.models.ObservationModel
import com.fieldbook.tracker.utilities.CategoryJsonUtil
import org.threeten.bp.OffsetDateTime
import com.fieldbook.tracker.brapi.model.Observation as BrapiObservation

class ObservationDao {

    /**
     * Repeated-observation summary for a single (plot, trait) pair.
     *
     * [latestValue] is the value of the highest-rep observation, which the DataGrid shows for
     * traits that don't have repeated measures enabled but still accumulated repeats (e.g.
     * observations imported over BrAPI, or a trait whose repeat parameter was later disabled).
     */
    data class RepeatSummary(val count: Int, val latestValue: String?)

    /** One row for [replaceAllForStudy]. [traitId] is the trait's internal id. */
    data class NewObservation(
        val plotId: String,
        val traitId: Int,
        val value: String,
        val collector: String,
        val timestamp: OffsetDateTime,
        val rep: String
    )

    /**
     * Reference values for outlier detection.
     *
     * [values] holds every numeric rep, while [plotCount] is the number of distinct plots they came
     * from. Reps of one plot tend to be similar, so plots, not values, measure how much data there is.
     */
    data class NumericReference(val values: List<Double>, val plotCount: Int)

    companion object {

        // rows written between checks for other threads waiting for the database
        private const val YIELD_INTERVAL = 200

        const val TAG = "ObservationDao"

        /**
         * For each observation unit in the study, the ids of the given traits that have a non-null value.
         * Units with none of the traits collected are absent from the map.
         * Used to skip collected entries without building the full export table.
         */
        fun getCollectedTraitIdsByUnit(studyId: Int, traitIds: List<String>): Map<Int, Set<String>> = withDatabase { db ->

            val ids = traitIds.mapNotNull { it.toIntOrNull() }.distinct()

            if (ids.isEmpty()) return@withDatabase emptyMap()

            val query = """
                SELECT units.${ObservationUnit.PK}, obs.${ObservationVariable.FK}
                FROM ${Observation.tableName} AS obs
                JOIN ${ObservationUnit.tableName} AS units ON units.observation_unit_db_id = obs.${ObservationUnit.FK}
                WHERE obs.${Study.FK} = $studyId AND units.${Study.FK} = $studyId
                    AND obs.value IS NOT NULL
                    AND obs.${ObservationVariable.FK} IN (${ids.joinToString(",")})
            """.trimIndent()

            db.rawQuery(query, null).use { cursor ->
                val collected = HashMap<Int, MutableSet<String>>()
                while (cursor.moveToNext()) {
                    collected.getOrPut(cursor.getInt(0)) { HashSet() }.add(cursor.getInt(1).toString())
                }
                collected
            }

        } ?: emptyMap()

        /**
         * Returns null when no observation carries [id].
         *
         * toFirst() answers a miss with an empty row rather than nothing, and ObservationModel
         * reads its columns through map delegates, so handing that row on produced a model that
         * threw NoSuchElementException on first field access instead of a null callers could
         * check. Spectral facts whose observation had been deleted crashed the trait that way.
         */
        fun getById(id: String): ObservationModel? = withDatabase { db ->

            db.query(Observation.tableName,
                where = "${Observation.PK} = ?",
                whereArgs = arrayOf(id))
                .toFirst()
                .takeIf { it.isNotEmpty() }
                ?.let { ObservationModel(it) }

        }

        fun getAllVariableDetails(includeDeleted: Boolean): Array<ObservationModel> = withDatabase { db ->

            val query = """
                SELECT *
                FROM observations
                JOIN observation_variables
                    ON observations.observation_variable_db_id = observation_variables.internal_id_observation_variable
                ${if (includeDeleted) "" else "WHERE CAST(study_id AS INTEGER) > 0"}
            """.trimIndent()

            db.rawQuery(query, arrayOf()).use { cursor ->

                cursor.toTable()
                    .map { ObservationModel(it) }
                    .sortedBy { it.rep.toInt() }
                    .toTypedArray()
            }

        } ?: emptyArray()

        fun getAll(): Array<ObservationModel> = withDatabase { db ->

            db.query(Observation.tableName)
                .toTable()
                .map { ObservationModel(it) }
                .toTypedArray()

        } ?: emptyArray()

        fun getAll(db: SQLiteDatabase): Array<ObservationModel> = db.query(Observation.tableName)
            .toTable()
            .map { ObservationModel(it) }
            .toTypedArray()

        fun getAll(studyId: String): Array<ObservationModel> = withDatabase { db ->

            db.query(Observation.tableName, where = "${Study.FK} = ?", whereArgs = arrayOf(studyId))
                .toTable()
                .map { ObservationModel(it) }
                .toTypedArray()

        } ?: emptyArray()

        fun getAllOfTrait(traitDbId: String): Array<ObservationModel> = withDatabase { db ->

            db.query(
                Observation.tableName,
                where = "${ObservationVariable.FK} = ?",
                whereArgs = arrayOf(traitDbId)
            )
                .toTable()
                .map { ObservationModel(it) }
                .toTypedArray()

        } ?: emptyArray()

        fun getAll(studyId: String, obsUnit: String): Array<ObservationModel> = withDatabase { db ->

            db.query(
                Observation.tableName, where = "${Study.FK} = ? AND ${ObservationUnit.FK} = ?",
                whereArgs = arrayOf(studyId, obsUnit)
            )
                .toTable()
                .map { ObservationModel(it) }
                .toTypedArray()

        } ?: emptyArray()

        /**
         * Creates a relational object of observation and observation variable rows
         * TODO: create a new model to differentiate between the relational and individual models
         */
        fun getAll(studyId: String, obsUnit: String, traitDbId: String): Array<ObservationModel> = withDatabase { db ->

            val query = """
                SELECT *
                FROM observations
                JOIN observation_variables
                    ON observations.observation_variable_db_id = observation_variables.internal_id_observation_variable
                WHERE study_id = ? AND observation_unit_id = ? AND observation_variable_db_id = ?
            """.trimIndent()

            //Log.d(TAG, query)

            db.rawQuery(query, arrayOf(studyId, obsUnit, traitDbId)).use {

                it.toTable()
                    .map { ObservationModel(it) }
                    .sortedBy { it.rep.toInt() }
                    .toTypedArray()
            }

            } ?: emptyArray()

        /**
         * Numeric values of a trait in a study, used as the reference for outlier detection.
         * Every rep of [excludeObsUnit] is left out so the value being checked can't skew it, and
         * values that aren't plain numbers (NA, math expressions) are dropped.
         * A plot only counts toward [NumericReference.plotCount] if at least one of its values is kept.
         */
        fun getNumericValuesForTrait(studyId: String, traitDbId: String, excludeObsUnit: String): NumericReference = withDatabase { db ->

            val query = """
                SELECT observation_unit_id, value
                FROM observations
                WHERE study_id = ? AND observation_variable_db_id = ? AND observation_unit_id != ?
            """.trimIndent()

            db.rawQuery(query, arrayOf(studyId, traitDbId, excludeObsUnit)).use { cursor ->

                val plots = HashSet<String>()

                val values = buildList {
                    while (cursor.moveToNext()) {
                        cursor.getString(1)?.toDoubleOrNull()?.takeIf { it.isFinite() }?.let {
                            add(it)
                            plots.add(cursor.getString(0) ?: "")
                        }
                    }
                }

                NumericReference(values, plots.size)
            }

        } ?: NumericReference(emptyList(), 0)

//        fun getAllFromAYear(startDate: String, endDate: String): Array<ObservationModel> = withDatabase { db ->
//
//            db.query(
//                    Observation.tableName,
//                    where = "SUBSTR(observation_time_stamp, 1, 10) BETWEEN ? AND ? AND study_id > 0",
//                    whereArgs = arrayOf(startDate, endDate)
//            )
//                    .toTable()
//                    .map { ObservationModel(it) }
//                    .toTypedArray()
//
//        } ?: emptyArray()

        fun getAllFromAYear(year: String): Array<ObservationModel> = withDatabase { db ->

            // Ordered by time rather than by rep. Sorting by repetition number groups every
            // rep 1 together, then every rep 2, which scrambles the chronology that the
            // statistics screen measures collection intervals from.
            val query = """
                SELECT *
                FROM observations
                JOIN observation_variables
                    ON observations.observation_variable_db_id = observation_variables.internal_id_observation_variable
                WHERE observation_time_stamp LIKE ? AND study_id > 0
                ORDER BY observations.observation_time_stamp
            """.trimIndent()

            //Log.d(TAG, query)

            db.rawQuery(query, arrayOf("$year%")).use {

                it.toTable()
                    .map { ObservationModel(it) }
                    .toTypedArray()
            }

        } ?: emptyArray()

        fun getAllRepeatedValues(studyId: String, obsUnit: String, traitDbId: String) =
            getAll(studyId, obsUnit, traitDbId)

        /**
         * Finds the minimum repeated value. With the new repeated value feature, users could potentially delete rep 1, which would break the default implementation
         * because by default we always update rep = 1
         */
        fun getDefaultRepeatedValue(studyId: String, obsUnit: String, traitDbId: String) =
            getAllRepeatedValues(studyId, obsUnit, traitDbId).minByOrNull { it.rep.toInt() }?.rep
                ?: "1"

        /**
         * Finds the maximum repeated value. Traits without repeated measures display the latest
         * rep, so this is the rep their edits and deletes must target.
         */
        fun getLatestRepeatedValue(studyId: String, obsUnit: String, traitDbId: String) =
            getAllRepeatedValues(studyId, obsUnit, traitDbId).maxByOrNull { it.rep.toInt() }?.rep
                ?: "1"

        /**
         * Highest rep of each unit and trait in the study, keyed by (observation unit id, trait id),
         * from the same observations as getNextRepeatedValue, so reps for many inserts can be
         * worked out from one query rather than a query per observation.
         */
        fun getMaxReps(studyId: String): Map<Pair<String, String>, Int> = withDatabase { db ->

            val maxReps = hashMapOf<Pair<String, String>, Int>()

            db.rawQuery(
                """
                SELECT observation_unit_id, observation_variable_db_id, MAX(CAST(rep AS INTEGER))
                FROM observations
                JOIN observation_variables
                    ON observations.observation_variable_db_id = observation_variables.internal_id_observation_variable
                WHERE study_id = ?
                GROUP BY observation_unit_id, observation_variable_db_id
                """.trimIndent(),
                arrayOf(studyId)
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    maxReps[cursor.getString(0) to cursor.getString(1)] = cursor.getInt(2)
                }
            }

            maxReps

        } ?: emptyMap()

        fun getNextRepeatedValue(studyId: String, obsUnit: String, traitDbId: String) =
            (getAllRepeatedValues(
                studyId,
                obsUnit,
                traitDbId
            ).maxByOrNull { it.rep.toInt() }?.rep?.toInt() ?: 0) + 1

        //false warning, cursor is closed in toTable
        @SuppressLint("Recycle")
        fun getHostImageObservations(ctx: Context, hostUrl: String, missingPhoto: Bitmap): List<FieldBookImage> = withDatabase { db ->

            db.rawQuery("""
                SELECT DISTINCT props.observationUnitDbId AS uniqueName,
                       props.observationUnitName AS firstName,
                obs.${Observation.PK} AS id, 
                obs.value AS value, 
                obs.observation_time_stamp,
                obs.observation_unit_id,
                obs.observation_db_id,
                obs.last_synced_time,
                obs.collector,
                obs.rep,
                
                study.${Study.PK} AS ${Study.FK},
                study.study_db_id,
                
                vars.external_db_id AS external_db_id,
                vars.observation_variable_name as observation_variable_name,
                vars.observation_variable_details
                
            FROM ${Observation.tableName} AS obs
            JOIN ${Migrator.sObservationUnitPropertyViewName} AS props ON obs.observation_unit_id = props.observationUnitDbId
            JOIN ${ObservationVariable.tableName} AS vars ON obs.${ObservationVariable.FK} = vars.${ObservationVariable.PK} 
            JOIN ${Study.tableName} AS study ON obs.${Study.FK} = study.${Study.PK}
           
            WHERE study.study_source IS NOT NULL
                AND obs.value <> ''
                AND vars.trait_data_source = ?
                AND vars.trait_data_source IS NOT NULL
                AND vars.observation_variable_field_book_format = 'photo'
                
        """.trimIndent(), arrayOf(hostUrl)).toTable().mapNotNull { row ->
                if (getStringVal(row, "observation_variable_name") != null)
                    FieldBookImage(
                        ctx,
                        getStringVal(row, "value"),
                        getStringVal(row, "observation_variable_name"),
                        missingPhoto
                    ).apply {
                        rep = getStringVal(row, "rep")
                        unitDbId = getStringVal(row, "uniqueName")
                        descriptiveOntologyTerms = listOf(getStringVal(row, "external_db_id"))
                        description = getStringVal(row, "observation_variable_details")
                        setTimestamp(getStringVal(row, "observation_time_stamp"))
                        fieldBookDbId = getStringVal(row, "id")
                        dbId = getStringVal(row, "observation_db_id")
                        setLastSyncedTime(getStringVal(row, "last_synced_time"))
                    } else null
            }

        } ?: emptyList()


        /**
        * Get all BrAPI export data categorized by type and status
        * @param studyId The study ID to get data for
        * @param hostUrl The BrAPI host URL
        * @return Map containing categorized observations
        */
        fun getBrAPIExportData(fieldId: String, hostUrl: String): Map<String, List<com.fieldbook.tracker.brapi.model.Observation>> = withDatabase { db ->
            // Create result containers
            val categories = mutableMapOf(
                "newObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "syncedObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "editedObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "newImageObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "syncedImageObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "editedImageObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "incompleteImageObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "userCreatedTraitObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "wrongSourceObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "userCreatedImageObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>(),
                "wrongSourceImageObservations" to mutableListOf<com.fieldbook.tracker.brapi.model.Observation>()
            )
            
            db.rawQuery("""
                SELECT 
                    obs.${Observation.PK} AS id,
                    obs.value,
                    obs.observation_time_stamp,
                    obs.observation_unit_id,
                    obs.observation_db_id,
                    obs.last_synced_time,
                    obs.collector,
                    obs.rep,
                    obs.${ObservationVariable.FK} AS internalVariableDbId,
                    study.${Study.PK} AS ${Study.FK},
                    study.study_db_id,
                    vars.external_db_id,
                    vars.observation_variable_name,
                    vars.observation_variable_field_book_format,
                    vars.trait_data_source,
                    vars.observation_variable_details
                FROM ${Observation.tableName} AS obs
                JOIN ${ObservationVariable.tableName} AS vars ON obs.${ObservationVariable.FK} = vars.${ObservationVariable.PK}
                JOIN ${Study.tableName} AS study ON obs.${Study.FK} = study.${Study.PK}
                WHERE obs.${Study.FK} = ?
                AND obs.value <> ''
            """.trimIndent(), arrayOf(fieldId)).use { cursor ->
                while (cursor.moveToNext()) {
                    val observation = com.fieldbook.tracker.brapi.model.Observation().apply {
                        fieldBookDbId = getStringVal(cursor, "id")
                        value = getStringVal(cursor, "value")
                        setTimestamp(getStringVal(cursor, "observation_time_stamp"))
                        unitDbId = getStringVal(cursor, "observation_unit_id")
                        dbId = getStringVal(cursor, "observation_db_id")
                        setLastSyncedTime(getStringVal(cursor, "last_synced_time"))
                        collector = getStringVal(cursor, "collector") ?: ""
                        studyId = getStringVal(cursor, "study_db_id")
                        variableDbId = getStringVal(cursor, "external_db_id")
                        variableName = getStringVal(cursor, "observation_variable_name")
                        rep = getStringVal(cursor, "rep")
                        variableDetails = getStringVal(cursor, "observation_variable_details")
                        internalVariableDbId = getStringVal(cursor, "internalVariableDbId")
                    }
                    
                    val format = getStringVal(cursor, "observation_variable_field_book_format")
                    val source = getStringVal(cursor, "trait_data_source")
                    val isPhoto = format == "photo"
                    
                    // Determine the category for this observation
                    val category = when {
                        // Source-based categories
                        source == "local" || source == null -> {
                            if (isPhoto) "userCreatedImageObservations" else "userCreatedTraitObservations"
                        }
                        source != hostUrl -> {
                            if (isPhoto) "wrongSourceImageObservations" else "wrongSourceObservations"
                        }
                        // Status-based categories
                        observation.dbId == null -> {
                            if (isPhoto) "newImageObservations" else "newObservations"
                        }
                        observation.lastSyncedTime == null -> {
                            if (isPhoto) "incompleteImageObservations" else "editedObservations" // Non-photos without sync time are considered edited
                        }
                        else -> {
                            val obsTimestamp = observation.timestamp
                            val syncTimestamp = observation.lastSyncedTime
                            
                            if (obsTimestamp == null || obsTimestamp <= syncTimestamp) {
                                if (isPhoto) "syncedImageObservations" else "syncedObservations"
                            } else {
                                if (isPhoto) "editedImageObservations" else "editedObservations"
                            }
                        }
                    }
                    
                    // Add to the appropriate list
                    categories[category]?.add(observation)
                }
            }
            
            categories
        } ?: mapOf(
            "newObservations" to emptyList(),
            "syncedObservations" to emptyList(),
            "editedObservations" to emptyList(),
            "newImageObservations" to emptyList(),
            "syncedImageObservations" to emptyList(),
            "editedImageObservations" to emptyList(),
            "incompleteImageObservations" to emptyList(),
            "userCreatedTraitObservations" to emptyList(),
            "wrongSourceObservations" to emptyList(),
            "userCreatedImageObservations" to emptyList(),
            "wrongSourceImageObservations" to emptyList()
        )

        /**
        * Get image details for a list of observations
        * @param ctx Context for file operations
        * @param observations List of observations to get image details for
        * @param missingPhoto Bitmap to use if image is missing
        * @return List of FieldBookImage objects
        */
        fun getImageDetails(ctx: Context, observations: List<com.fieldbook.tracker.brapi.model.Observation>, missingPhoto: Bitmap): List<FieldBookImage> {
            return observations.mapNotNull { observation ->
                if (observation.value.isNullOrEmpty()) {
                    Log.e("ObservationDao", "Empty image path for observation: ${observation.fieldBookDbId}")
                    return@mapNotNull null
                }
                
                try {
                    // Create the FieldBookImage object with the missing photo fallback
                    // The actual image loading will happen later in loadImage()
                    FieldBookImage(ctx, observation.value, observation.variableName, missingPhoto).apply {
                        rep = observation.rep
                        unitDbId = observation.unitDbId
                        descriptiveOntologyTerms = listOf(observation.variableDbId)
                        description = observation.variableDetails
                        setTimestamp(observation.timestamp)
                        fieldBookDbId = observation.fieldBookDbId
                        dbId = observation.dbId
                        setLastSyncedTime(observation.lastSyncedTime)
                    }
                } catch (e: Exception) {
                    Log.e("ObservationDao", "Error creating FieldBookImage for observation: ${observation.fieldBookDbId}", e)
                    null
                }
            }
        }

        /**
         * important note:  observationUnitDbId and observationUnitName are unit attributes that
         * are required to have for brapi fields; otherwise, this query will fail.
         */
        @SuppressLint("Recycle")
        fun getBrapiObservations(fieldId: Int, hostUrl: String): List<com.fieldbook.tracker.brapi.model.Observation> = withDatabase { db ->
            db.rawQuery("""
                SELECT
                    DISTINCT obs.observation_unit_id AS unitDbId,
                    obs.${Observation.PK} AS id, 
                    obs.value AS value, 
                    obs.observation_time_stamp,
                    obs.observation_unit_id,
                    obs.observation_variable_db_id,
                    obs.observation_db_id,
                    obs.last_synced_time,
                    obs.collector,
                    obs.rep,
                    study.${Study.PK} AS ${Study.FK},
                    study.study_db_id, 
                    vars.external_db_id AS external_db_id,
                    vars.observation_variable_name as observation_variable_name, 
                    vars.observation_variable_details,
                    vars.observation_variable_field_book_format as observation_variable_field_book_format
                FROM ${Observation.tableName} AS obs
                JOIN ${ObservationVariable.tableName} AS vars ON obs.${ObservationVariable.FK} = vars.${ObservationVariable.PK} 
                JOIN ${Study.tableName} AS study ON obs.${Study.FK} = study.${Study.PK}
                WHERE obs.study_id = ?
                    AND study.study_source IS NOT NULL
                    AND obs.value <> ''
                    AND vars.trait_data_source = ?
                    AND vars.trait_data_source IS NOT NULL
                    AND vars.observation_variable_field_book_format <> 'photo'
                    
        """.trimIndent(), arrayOf(fieldId.toString(), hostUrl)).toTable()
                .map { row -> com.fieldbook.tracker.brapi.model.Observation().apply {
                    rep = getStringVal(row, "rep")
                    unitDbId = getStringVal(row, "unitDbId")
                    variableDbId = getStringVal(row, "external_db_id")
                    internalVariableDbId = getStringVal(row, "observation_variable_db_id")
                    value = CategoryJsonUtil.processValue(row)
                    variableName = getStringVal(row, "observation_variable_name")
                    fieldBookDbId = getStringVal(row, "id")
                    dbId = getStringVal(row, "observation_db_id")
                    setTimestamp(getStringVal(row, "observation_time_stamp"))
                    setLastSyncedTime(getStringVal(row, "last_synced_time"))
                    collector = getStringVal(row, "collector")
                    studyId = getStringVal(row, "study_db_id")
                } }

        } ?: emptyList()

        private fun getStringVal(row: Map<String, Any?>?, column: String?) : String? {
            if(row != null && column != null){
                if (row[column] != null){
                    return row[column].toString()
                }
            }
            return null
        }

         /**
        * Gets the count of missing observations for a trait across all studies
        * @param traitDbId The trait ID to check
        * @return The count of observation units that don't have an observation for this trait
        */
        fun getMissingObservationsCount(traitDbId: String): Int = withDatabase { db ->
            // First get all observations for this trait
            val observations = getAllOfTrait(traitDbId)
            
            // Extract the unique study IDs that have observations for this trait
            val studiesWithObservations = observations.map { it.study_id }.distinct()
            
            if (studiesWithObservations.isEmpty()) {
                // If no studies have observations for this trait, return 0
                return@withDatabase 0
            }
            
            // Build a query to count all observation units in these studies
            val placeholders = studiesWithObservations.joinToString(",") { "?" }
            val studyArgs = studiesWithObservations.toTypedArray()

            // Count total observation units in these studies
            val totalUnitsQuery = """
                SELECT COUNT(*) as total_units
                FROM ${ObservationUnit.tableName}
                WHERE ${Study.FK} IN ($placeholders)
            """

            val totalUnits = db.rawQuery(totalUnitsQuery, studyArgs).use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getInt(cursor.getColumnIndexOrThrow("total_units"))
                } else {
                    0
                }
            }

            // Count observation units that already have observations for this trait
            val observedUnitsQuery = """
                SELECT COUNT(DISTINCT ${ObservationUnit.FK}) as observed_units
                FROM ${Observation.tableName}
                WHERE ${Study.FK} IN ($placeholders)
                AND ${ObservationVariable.FK} = ?
            """

            val observedUnits = db.rawQuery(observedUnitsQuery, studyArgs + traitDbId).use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getInt(cursor.getColumnIndexOrThrow("observed_units"))
                } else {
                    0
                }
            }
            
            // Return the difference (missing observations)
            totalUnits - observedUnits
        } ?: 0

        fun getWrongSourceImageObservations(ctx: Context, hostUrl: String, missingPhoto: Bitmap): List<FieldBookImage> = withDatabase { db ->

            db.query(sRemoteImageObservationsViewName, where = "trait_data_source <> ?", whereArgs = arrayOf(hostUrl)).toTable()
                    .mapNotNull { row -> if (getStringVal(row, "observation_variable_name") != null)
                        FieldBookImage(
                            ctx,
                            getStringVal(row, "value"),
                            getStringVal(row, "observation_variable_name"),
                            missingPhoto
                        ).apply {
                            this.fieldBookDbId = getStringVal(row, "id")
                        } else null
                    }

        } ?: emptyList()

        /**
         * Original query joins observations that are remote but do not match the hostUrl and are not images.
         */
        fun getWrongSourceObservations(hostUrl: String): List<com.fieldbook.tracker.brapi.model.Observation> = withDatabase { db ->

            db.query(sNonImageObservationsViewName,
                    where = "trait_data_source <> ? AND trait_data_source <> 'local' AND trait_data_source IS NOT NULL",
                    whereArgs = arrayOf(hostUrl)).toTable()
                    .map { row -> com.fieldbook.tracker.brapi.model.Observation().apply {
                        this.fieldBookDbId = getStringVal(row, "id")
                        this.value = CategoryJsonUtil.processValue(row)
                    } }

        } ?: emptyList()

        fun getUserTraitImageObservations(
            ctx: Context,
            studyId: String,
            missingPhoto: Bitmap
        ): List<FieldBookImage> = withDatabase { db ->

            db.query(
                sLocalImageObservationsViewName,
                where = "${Study.FK} = ?",
                whereArgs = arrayOf(studyId)
            ).toTable()
                .mapNotNull { row ->
                    if (getStringVal(row, "observation_variable_name") != null)
                        FieldBookImage(
                            ctx,
                            getStringVal(row, "value"),
                            getStringVal(row, "observation_variable_name"),
                            missingPhoto
                        ).apply {
                            this.fieldBookDbId = getStringVal(row, "id")
                        } else null
                    }

        } ?: emptyList()

        fun getLocalObservations(studyId: String): List<com.fieldbook.tracker.brapi.model.Observation> =
            withDatabase { db ->

                db.query(
                    sNonImageObservationsViewName,
                    where = "study_db_id = ? AND (trait_data_source = 'local' OR trait_data_source IS NULL)",
                    whereArgs = arrayOf(studyId)
                ).toTable()
                    .map { row ->
                        com.fieldbook.tracker.brapi.model.Observation().apply {
                            this.fieldBookDbId = getStringVal(row, "id")
                            this.value = CategoryJsonUtil.processValue(row)
                        }
                    }

            } ?: emptyList()

        /**
         * This function is used in the Collect activity.
         * Brapi observations have an extra lastTimeSynced field that is compared with the observed time stamp.
         * If the observation is synced or edited the value is replaced with NA and a warning is shown.
         */
        fun isBrapiSynced(
            studyId: String,
            plotId: String,
            traitDbId: String,
            rep: String
        ): Boolean = withDatabase {

            getObservation(studyId, plotId, traitDbId, rep)?.let { observation ->

                observation.status in arrayOf(
                    com.fieldbook.tracker.brapi.model.BrapiObservation.Status.SYNCED,
                    com.fieldbook.tracker.brapi.model.BrapiObservation.Status.EDITED
                )

            }

        } ?: false

        /**
         * In this case parent is the variable name and trait is the format
         */
        fun insertObservation(
            plotId: String, traitDbId: String,
            value: String, person: String, location: String,
            notes: String, studyId: String, observationDbId: String?,
            timestamp: OffsetDateTime?,
            lastSyncedTime: OffsetDateTime?,
            rep: String? = (getRep(studyId, plotId, traitDbId) + 1).toString(),
            audioUri: String? = null,
            videoUri: String? = null,
            photoUri: String? = null
         ): Long = withDatabase { db ->

            val traitObj = ObservationVariableDao.getTraitById(traitDbId)
            val internalTraitId = if (traitObj == null) {
                -1
            } else {
                traitObj.id
            }

            val ts = timestamp?.format(internalTimeFormatter) ?: try {
                OffsetDateTime.now().format(internalTimeFormatter)
            } catch (_: Exception) { //ZoneRulesException
                String()
            }

            //remove null control characters which are added to strings by some devices (Samsung)
            //when the user pastes clipboard data
            val removeNullCharacters = value.replace("\u0000", "")
            db.insert(Observation.tableName, null, contentValuesOf(
                "observation_db_id" to observationDbId,
                "value" to removeNullCharacters,
                "observation_time_stamp" to ts,
                "collector" to person,
                "geo_coordinates" to location,
                "last_synced_time" to lastSyncedTime?.format(internalTimeFormatter),
                "rep" to rep,
                "notes" to notes,
                "audio_uri" to audioUri,
                "video_uri" to videoUri,
                "photo_uri" to photoUri,
                Study.FK to studyId.toInt(),
                ObservationUnit.FK to plotId,
                ObservationVariable.FK to internalTraitId
            ))

        }.also { ObservationChangeTracker.markChanged() } ?: -1L

        fun getUserDetail(studyId: String, plotId: String): HashMap<String, String> =
            withDatabase { db ->

                val query = """
                    SELECT DISTINCT
                    V.observation_variable_name,
                    V.observation_variable_field_book_format,
                    obs.value,
                    obs.${ObservationUnit.FK}
                    FROM observations AS obs
                    JOIN observation_variables AS V 
                        ON V.${ObservationVariable.PK} = obs.${ObservationVariable.FK}
                    WHERE obs.${ObservationUnit.FK} = ? AND obs.${Study.FK} = ?
                """.trimIndent()

                //Log.d(TAG, query)

                db.rawQuery(query, arrayOf(plotId, studyId)).use {
                    hashMapOf(*it.toTable().map { row ->
                        (row["observation_variable_name"] as? String ?: "") to (row["value"]?.toString() ?: "")
                    }.toTypedArray())
                }

        } ?: hashMapOf()

        /**
         * Should be used for observations imported via BrAPI.
         * This function builds a BrAPI observation that has a specific last synced time field.
         *
         * @param studyId the field identifier
         * @param plotId the unique name of the currently selected field
         * @param parent the variable name of the observation
         */
        fun getObservation(
            studyId: String,
            plotId: String,
            traitDbId: String,
            rep: String
        ): BrapiObservation? = withDatabase { db ->

            BrapiObservation().apply {

                val query = """
                    SELECT ${Observation.PK}, ${ObservationUnit.FK}, observation_db_id, observation_time_stamp, last_synced_time
                    FROM observations
                    JOIN observation_variables 
                        ON observations.observation_variable_db_id = observation_variables.internal_id_observation_variable
                    WHERE study_id = ? AND observation_variable_db_id = ? AND ${ObservationUnit.FK} = ? AND rep = ?
                """.trimIndent()

                //Log.d(TAG, query)

                db.rawQuery(query, arrayOf(studyId, traitDbId, plotId, rep)).use {
                    it.toFirst().let { row ->
                        dbId = getStringVal(row, "observation_db_id")
                        unitDbId = getStringVal(row, ObservationUnit.FK)
                        setRep(getStringVal(row, "rep"))
                        setTimestamp(getStringVal(row, "observation_time_stamp"))
                        setLastSyncedTime(getStringVal(row, "last_synced_time"))
                    }
                }
            }
        }

        /**
         * Pattern match to find observation values that contain a Uri
         */
        fun getObservationByValue(value: String): ObservationModel? = withDatabase { db ->

            ObservationModel(db.query(Observation.tableName,
                where = "value LIKE ?",
                whereArgs = arrayOf("%$value")).toFirst())
        }

        /**
         * Deletes all observations for a given variable on a plot.
         * @param id: the study id
         * @param rid: the unique plot name
         * @param parent: the observation variable (trait) name
         * @param rep: the repeated obs. index
         */
        fun deleteTrait(studyId: String, plotId: String, traitDbId: String, rep: String) =
            withDatabase { db ->
                db.delete(
                    Observation.tableName,
                    "${Study.FK} = ? AND ${ObservationUnit.FK} = ? AND observation_variable_db_id = ? AND rep = ?",
                    arrayOf(studyId, plotId, traitDbId, rep)
                )
            }.also { ObservationChangeTracker.markChanged() }

        fun deleteTraitByValue(studyId: String, plotId: String, traitDbId: String, value: String) =
            withDatabase { db ->

                db.delete(
                    Observation.tableName,
                    "${Study.FK} = ? AND ${ObservationUnit.FK} = ? AND observation_variable_db_id = ? AND value = ?",
                    arrayOf(studyId, plotId, traitDbId, value)
                )
            }.also { ObservationChangeTracker.markChanged() }

        fun delete(id: String) = withDatabase { db ->
            db.delete(Observation.tableName,
                "${Observation.PK} = ?", arrayOf(id))
        }.also { ObservationChangeTracker.markChanged() }

        fun deleteAllForStudy(studyId: String) = withDatabase { db ->
            db.delete(Observation.tableName, "${Study.FK} = ?", arrayOf(studyId))
        }.also { ObservationChangeTracker.markChanged() }

        /**
         * Replaces every observation in a study with [observations], in one transaction.
         *
         * For bulk writes such as the generated sample field. Inserting through [insertObservation]
         * looks the trait up and commits once per row, which for a whole field held the database
         * long enough to stall any screen reading it. Here the trait id is given, and nothing is
         * visible to readers until all of it is written.
         */
        fun replaceAllForStudy(studyId: String, observations: List<NewObservation>) = withDatabase { db ->

            db.beginTransaction()
            try {
                db.delete(Observation.tableName, "${Study.FK} = ?", arrayOf(studyId))

                observations.forEach { observation ->
                    db.insert(Observation.tableName, null, contentValuesOf(
                        "observation_db_id" to null,
                        "value" to sanitizeValue(observation.value),
                        "observation_time_stamp" to observation.timestamp.format(internalTimeFormatter),
                        "collector" to observation.collector,
                        "geo_coordinates" to "",
                        "last_synced_time" to null,
                        "rep" to observation.rep,
                        "notes" to "",
                        Study.FK to studyId.toInt(),
                        ObservationUnit.FK to observation.plotId,
                        ObservationVariable.FK to observation.traitId
                    ))
                }

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }

        }.also { ObservationChangeTracker.markChanged() }

        /**
         * Mirrors the null-control-character stripping that [insertObservation] applies, so a value
         * read back out of the database can be compared against the value that was submitted.
         */
        fun sanitizeValue(value: String?): String = (value ?: String()).filterNot { it.code == 0 }

        /**
         * Reads back the value stored under an observation's primary key.
         * Returns null when no such row exists, which is how a write that never landed is told
         * apart from one that saved an empty value.
         */
        fun getValueById(id: String): String? = withDatabase { db ->

            db.rawQuery(
                "SELECT value FROM ${Observation.tableName} WHERE ${Observation.PK} = ? LIMIT 1",
                arrayOf(id)
            ).use { cursor ->

                if (cursor.moveToFirst()) cursor.getString(0) ?: String() else null
            }
        }

        /**
         * @return the number of rows actually updated, so callers can tell a no-op apart from a save
         */
        fun updateObservationModels(db: SQLiteDatabase, observations: List<ObservationModel>): Int {

            var updated = 0

            observations.forEach {

                val content = it.toContentValues()
                updated += db.update(
                    Observation.tableName,
                    content,
                    "${Observation.PK} = ?", arrayOf(it.internal_id_observation.toString())
                )
            }

            ObservationChangeTracker.markChanged()

            return updated
        }

        /**
         * Parameter is a list of BrAPI Observations,
         * any entry in the DB with given observation_db_id will be updated.
         */
        fun updateObservationsByBrapiId(observations: List<BrapiObservation>) = withDatabase { db ->

            observations.forEach {

                db.update(
                    Observation.tableName,
                        ContentValues().apply {
                            put("collector", it.collector)
                            put("value", it.value)
                            put("observation_db_id", it.dbId)
                            put("last_synced_time", it.lastSyncedTime.format(internalTimeFormatter))
                        },
                        "observation_db_id = ?", arrayOf(it.dbId))

            }
        }.also { ObservationChangeTracker.markChanged() }

        fun updateObservationsByFieldBookId(observations: List<BrapiObservation>) = withDatabase { db ->

            observations.forEach {

                db.update(
                    Observation.tableName,
                    ContentValues().apply {
                        put("collector", it.collector)
                        put("value", it.value)
                        put("observation_db_id", it.dbId)
                        put("last_synced_time", it.lastSyncedTime.format(internalTimeFormatter))
                    },
                    "${Observation.PK} = ?", arrayOf(it.fieldBookDbId))

            }
        }.also { ObservationChangeTracker.markChanged() }

        /**
         * Records an upload's result, the BrAPI id and when it was synced. Unlike
         * [updateObservationsByFieldBookId] the value and collector are left alone: the row
         * already holds the local value, and Collect may have changed it while the upload was in
         * flight.
         */
        fun markObservationsSynced(observations: List<BrapiObservation>) = withDatabase { db ->

            observations.forEach {

                db.update(
                    Observation.tableName,
                    ContentValues().apply {
                        put("observation_db_id", it.dbId)
                        put("last_synced_time", it.lastSyncedTime.format(internalTimeFormatter))
                    },
                    "${Observation.PK} = ?", arrayOf(it.fieldBookDbId))

            }
        }.also { ObservationChangeTracker.markChanged() }

        /**
         * Writes server values over local observations that are still unedited, as
         * [updateObservationsByBrapiId] does unconditionally. Each row is checked again in the same
         * transaction that writes it, so an edit made in Collect after a sync read the observations
         * is never overwritten. Between rows the transaction gives way to other threads waiting for
         * the database, a large update would freeze them otherwise.
         *
         * @return the BrAPI ids of the observations skipped because they were edited, or no longer
         * exist. Every id when the database is unavailable, nothing was written.
         */
        fun updateUneditedObservationsByBrapiId(observations: List<BrapiObservation>): Set<String> = withDatabase { db ->

            val skipped = mutableSetOf<String>()

            db.beginTransaction()

            try {

                observations.forEachIndexed { index, obs ->

                    if (index > 0 && index % YIELD_INTERVAL == 0) db.yieldIfContendedSafely()

                    val editedSinceSync = db.rawQuery(
                        "SELECT observation_time_stamp, last_synced_time FROM ${Observation.tableName} WHERE observation_db_id = ?",
                        arrayOf(obs.dbId)
                    ).use { cursor ->

                        if (!cursor.moveToFirst()) return@use true

                        val local = BrapiObservation().apply {
                            setTimestamp(cursor.getString(0))
                            setLastSyncedTime(cursor.getString(1))
                        }

                        val syncedTime = local.lastSyncedTime
                        val editTime = local.timestamp
                        syncedTime == null || (editTime != null && editTime > syncedTime)
                    }

                    if (editedSinceSync) {
                        obs.dbId?.let { skipped.add(it) }
                        return@forEachIndexed
                    }

                    db.update(
                        Observation.tableName,
                        ContentValues().apply {
                            put("collector", obs.collector)
                            put("value", obs.value)
                            put("observation_db_id", obs.dbId)
                            put("last_synced_time", obs.lastSyncedTime.format(internalTimeFormatter))
                        },
                        "observation_db_id = ?", arrayOf(obs.dbId))
                }

                db.setTransactionSuccessful()

            } finally {

                db.endTransaction()

            }

            skipped

        }.also { ObservationChangeTracker.markChanged() } ?: observations.mapNotNull { it.dbId }.toSet()

        fun updateObservationMediaUris(observation: ObservationModel) = withDatabase {
            db.update(Observation.tableName, contentValuesOf().apply {
                put("value", observation.value)
                put("rep", observation.rep)
                put("audio_uri", observation.audio_uri)
                put("video_uri", observation.video_uri)
                put("photo_uri", observation.photo_uri)
            },
                "${Observation.PK} = ?", arrayOf(observation.internal_id_observation.toString())
            )
        }.also { ObservationChangeTracker.markChanged() }

        fun updateObservation(observation: ObservationModel) = withDatabase { db ->

            db.update(Observation.tableName,
                (contentValuesOf(*observation.map.map { it.key to it.value }.toTypedArray())
                    .also {
                        it.put("value", observation.value)
                    }),
                "internal_id_observation = ?",
                arrayOf(observation.internal_id_observation.toString())
                )
        }.also { ObservationChangeTracker.markChanged() }

        fun updateObservationValue(
            id: Int,
            value: String
        ) = withDatabase { db ->
            db.update(Observation.tableName,
                ContentValues().apply {
                    put("value", value)
                },
                "${Observation.PK} = ?",
                arrayOf(id.toString())
            )
        }.also { ObservationChangeTracker.markChanged() }

        /**
         * Records the BrAPI id an image was given when its details were posted, before its content
         * is uploaded. Without a sync time it counts as an incomplete image, which a sync finishes
         * with the image calls for an existing image.
         */
        fun markImageCreated(fieldBookDbId: String?, dbId: String?) = withDatabase {

            if (fieldBookDbId == null || dbId == null) return@withDatabase 0

            it.update(Observation.tableName,

                    ContentValues().apply {
                        put("observation_db_id", dbId)
                        putNull("last_synced_time")
                    },
                    Observation.PK + " = ?", arrayOf(fieldBookDbId))
        }.also { ObservationChangeTracker.markChanged() }

        fun updateImage(image: FieldBookImage) = withDatabase {

            it.update(Observation.tableName,

                    ContentValues().apply {
                        put("observation_db_id", image.dbId)
                        put("last_synced_time", image.lastSyncedTime.format(internalTimeFormatter))
                    },
                    Observation.PK + " = ?", arrayOf(image.fieldBookDbId))
        }.also { ObservationChangeTracker.markChanged() }


        /**
         * Returns the integer value of rep for the latest repeated value.
         * Rep always starts at 1.
         * In this case parent is the variable name and rid is the observation unit id
         */
        fun getRep(studyId: String, plotId: String, traitDbId: String): Int = withDatabase { db ->

            val query = """
                SELECT *
                FROM observations
                WHERE study_id = ? AND observation_unit_id = ? AND observation_variable_db_id = ?
            """.trimIndent()

            //Log.d(TAG, query)

            db.rawQuery(query, arrayOf(studyId, plotId, traitDbId)).use { cursor ->
                cursor.toTable().size
            }

        } ?: 0

        /**
         * Returns a map of (plotId, traitDbId) -> [RepeatSummary] for all (plot, trait) pairs in a
         * study that have more than one observation. Used by DataGridActivity to avoid per-cell
         * repeated-value queries.
         */
        fun getRepeatSummariesForStudy(studyId: String): Map<Pair<String, String>, RepeatSummary> =
            withDatabase { db ->
                val map = mutableMapOf<Pair<String, String>, RepeatSummary>()
                // SQLite guarantees that when a query contains exactly one max() aggregate, bare
                // columns in the result set (here `value`) are taken from the same input row that
                // produced that maximum — so `value` is the highest-rep observation's value.
                val cursor = db.rawQuery(
                    """
                    SELECT observation_unit_id,
                           observation_variable_db_id,
                           COUNT(*) AS cnt,
                           MAX(CAST(rep AS INTEGER)) AS max_rep,
                           value
                    FROM observations
                    WHERE study_id = ?
                    GROUP BY observation_unit_id, observation_variable_db_id
                    HAVING COUNT(*) > 1
                    """.trimIndent(),
                    arrayOf(studyId)
                )
                cursor.use {
                    while (it.moveToNext()) {
                        val plotId = it.getString(0)
                        val traitId = it.getString(1)
                        val count = it.getInt(2)
                        val latestValue = it.getString(4)
                        map[Pair(plotId, traitId)] = RepeatSummary(count, latestValue)
                    }
                }
                map
            } ?: emptyMap()
    }
}