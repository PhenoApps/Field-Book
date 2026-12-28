package com.fieldbook.tracker.database.dao

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.fieldbook.tracker.database.Migrator.ObservationUnit
import com.fieldbook.tracker.database.Migrator.Study
import com.fieldbook.tracker.database.models.ObservationUnitModel
import com.fieldbook.tracker.database.query
import com.fieldbook.tracker.database.toFirst
import com.fieldbook.tracker.database.toTable
import com.fieldbook.tracker.database.withDatabase

class ObservationUnitDao {

    companion object {

        fun checkUnique(values: HashMap<String, String>): Boolean = withDatabase { db ->

            var result = true

            db.query(ObservationUnit.tableName,
                    select = arrayOf("observation_unit_db_id")).toTable().forEach {
                if (it["observation_unit_db_id"] in values.keys) {
                    result = false
                }
            }

            result

        } ?: false

        /**
         * Finds which of [ids] are already used as unique identifiers.
         * @return each id in use mapped to the alias of the field that holds it
         */
        fun getFieldAliasesForIds(ids: Collection<String>): Map<String, String> = withDatabase { db ->

            val wanted = ids.toHashSet()
            val found = LinkedHashMap<String, String>()

            db.rawQuery("""
                SELECT unit.observation_unit_db_id, study.study_alias
                FROM ${ObservationUnit.tableName} AS unit
                JOIN ${Study.tableName} AS study ON unit.${Study.FK} = study.${Study.PK}
            """.trimIndent(), null).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    if (id in wanted && id !in found) {
                        found[id] = cursor.getString(1) ?: ""
                    }
                }
            }

            found

        } ?: emptyMap()

        fun getAll(): Array<ObservationUnitModel> = withDatabase { db ->

            arrayOf(*db.query(ObservationUnit.tableName)
                .toTable()
                .map { ObservationUnitModel(it) }
                .toTypedArray())

        } ?: emptyArray()

        fun getAll(db: SQLiteDatabase): Array<ObservationUnitModel> =
            arrayOf(*db.query(ObservationUnit.tableName)
                .toTable()
                .map { ObservationUnitModel(it) }
                .toTypedArray())

        fun getById(id: String): ObservationUnitModel? = withDatabase { db ->

            val map = db.query(
                ObservationUnit.tableName,
                where = "observation_unit_db_id = ?",
                whereArgs = arrayOf(id)
            ).toFirst()

            if ("observation_unit_db_id" in map.keys) {
                ObservationUnitModel(map)
            } else {
                null
            }
        }

        /**
        * Find observation units matching a search attribute value
        * @param studyId The study ID to search within
        * @param searchValue The value to search for
        * @return Array of matching observation unit models, or empty array if none found
        */
        fun getBySearchAttribute(studyId: Int, searchValue: String): Array<ObservationUnitModel> = withDatabase { db ->

            Log.d("Field Book", "getBySearchAttribute called with studyId: $studyId, searchValue: $searchValue")

            val query = """
                SELECT ou.*
                FROM ${ObservationUnit.tableName} ou
                JOIN observation_units_values ouv ON 
                    ou.${ObservationUnit.PK} = ouv.observation_unit_id
                    AND ouv.study_id = ?
                    AND ouv.observation_unit_value_name = ?
                    AND ouv.observation_unit_attribute_db_id IN (
                        SELECT internal_id_observation_unit_attribute
                        FROM observation_units_attributes
                        WHERE observation_unit_attribute_name = (
                            SELECT observation_unit_search_attribute
                            FROM ${Study.tableName}
                            WHERE ${Study.PK} = ?
                        )
                    )
            """

            db.rawQuery(query, arrayOf(
                studyId.toString(),
                searchValue,
                studyId.toString()
            ))
            .toTable()
            .map { ObservationUnitModel(it) }
            .toTypedArray()
        } ?: emptyArray()

        /**
         * Lists every observation unit with its search attribute value, used to suggest similar ids
         * when a search has no exact match.
         * Reads all studies in one query, because each query has to scan the whole values table.
         * @return study id to pairs of observation unit db id and search attribute value (null if the unit has none)
         */
        fun getSearchAttributeValues(): Map<Int, List<Pair<String, String?>>> = withDatabase { db ->

            val query = """
                SELECT ou.${Study.FK}, ou.observation_unit_db_id, search.search_value
                FROM ${ObservationUnit.tableName} ou
                LEFT JOIN (
                    SELECT ouv.observation_unit_id AS unit_id,
                        ouv.study_id AS unit_study_id,
                        ouv.observation_unit_value_name AS search_value
                    FROM observation_units_values ouv
                    JOIN ${Study.tableName} s ON s.${Study.PK} = ouv.study_id
                    JOIN observation_units_attributes oua ON
                        oua.internal_id_observation_unit_attribute = ouv.observation_unit_attribute_db_id
                        AND oua.observation_unit_attribute_name = s.observation_unit_search_attribute
                ) search ON
                    search.unit_id = ou.${ObservationUnit.PK}
                    AND search.unit_study_id = ou.${Study.FK}
            """

            val valuesByStudy = mutableMapOf<Int, MutableList<Pair<String, String?>>>()

            db.rawQuery(query, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val unitId = cursor.getString(1) ?: continue
                    valuesByStudy.getOrPut(cursor.getInt(0)) { mutableListOf() }
                        .add(unitId to cursor.getString(2))
                }
            }

            valuesByStudy
        } ?: emptyMap()

        fun getAll(eid: Int): Array<ObservationUnitModel> = withDatabase { db ->

            arrayOf(*db.query(ObservationUnit.tableName,
                    where = "${Study.FK} = ?",
                    whereArgs = arrayOf(eid.toString())).toTable()
                    .map { ObservationUnitModel(it) }
                    .toTypedArray())

        } ?: emptyArray()

        /**
         * Updates a given observation unit row with a geo coordinates string.
         */
        fun updateObservationUnit(unit: ObservationUnitModel, geoCoordinates: String) =
            withDatabase { db ->

                db.update(
                    ObservationUnit.tableName,
                    ContentValues().apply {
                        put("geo_coordinates", geoCoordinates)
                    },
                    "${ObservationUnit.PK} = ?",
                    arrayOf(unit.internal_id_observation_unit.toString())
                )

            }

        fun updateObservationUnitModel(
            db: SQLiteDatabase,
            unit: ObservationUnitModel,
            geoCoordinates: String
        ) {

            db.update(
                ObservationUnit.tableName,
                ContentValues().apply {
                    put("geo_coordinates", geoCoordinates)
                },
                "${ObservationUnit.PK} = ?", arrayOf(unit.internal_id_observation_unit.toString())
            )

        }

        fun updateObservationUnitModels(db: SQLiteDatabase, models: List<ObservationUnitModel>) {

            models.forEach { unit ->

                updateObservationUnitModel(db, unit, unit.geo_coordinates ?: "")
            }
        }
    }
}