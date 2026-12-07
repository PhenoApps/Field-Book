package com.fieldbook.tracker.database.migrators

import android.database.sqlite.SQLiteDatabase

/**
 * Indexes observations by field and trait.
 * Outlier detection and the per-trait observation queries filter on these columns,
 * which previously scanned every observation in every field.
 */
class ObservationIndexMigratorVersion22 : FieldBookMigrator {

    companion object {
        const val TAG = "ObservationIndexMigratorVersion22"
        const val VERSION = 22
    }

    override fun migrate(db: SQLiteDatabase): Result<Any> = runCatching {
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_observations_study_variable " +
                "ON observations(study_id, observation_variable_db_id)"
        )
    }
}
