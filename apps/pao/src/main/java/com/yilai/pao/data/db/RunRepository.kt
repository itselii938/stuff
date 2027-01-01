package com.yilai.pao.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOn

class RunRepository private constructor(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "pao_runs.db"
        private const val DATABASE_VERSION = 2

        private const val TABLE_RUNS = "runs"
        private const val TABLE_POINTS = "location_points"

        @Volatile
        private var INSTANCE: RunRepository? = null

        fun getInstance(context: Context): RunRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: RunRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val dbUpdatesFlow = MutableSharedFlow<Unit>(
        replay = 1,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    ).apply { tryEmit(Unit) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_RUNS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                startTimeMillis INTEGER NOT NULL,
                endTimeMillis INTEGER NOT NULL,
                durationMillis INTEGER NOT NULL,
                distanceMeters REAL NOT NULL,
                avgPaceSecPerKm INTEGER NOT NULL,
                maxSpeedMps REAL NOT NULL,
                totalSteps INTEGER NOT NULL,
                avgCadenceSpm INTEGER NOT NULL,
                elevationGainMeters REAL NOT NULL,
                caloriesBurned INTEGER NOT NULL,
                avgVerticalOscillation REAL NOT NULL DEFAULT 0.0,
                avgTemperature REAL NOT NULL DEFAULT 0.0,
                avgHumidity REAL NOT NULL DEFAULT 0.0,
                avgLightLux REAL NOT NULL DEFAULT 0.0,
                aiInsightsText TEXT,
                isCompleted INTEGER NOT NULL
            )
            """
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_POINTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                runId INTEGER NOT NULL,
                timestampMillis INTEGER NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                altitude REAL NOT NULL,
                speedMps REAL NOT NULL,
                stepCountAtPoint INTEGER NOT NULL,
                cadenceSpm INTEGER NOT NULL,
                verticalOscillation REAL NOT NULL DEFAULT 0.0,
                temperature REAL NOT NULL DEFAULT 0.0,
                lightLux REAL NOT NULL DEFAULT 0.0,
                FOREIGN KEY(runId) REFERENCES $TABLE_RUNS(id) ON DELETE CASCADE
            )
            """
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_POINTS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_RUNS")
        onCreate(db)
    }

    fun getAllRunsFlow(): Flow<List<RunEntity>> = kotlinx.coroutines.flow.flow {
        dbUpdatesFlow.collect {
            emit(getAllRuns())
        }
    }.flowOn(Dispatchers.IO)

    fun getAllRuns(): List<RunEntity> {
        val list = mutableListOf<RunEntity>()
        val db = readableDatabase
        val cursor = db.query(TABLE_RUNS, null, null, null, null, null, "startTimeMillis DESC")
        cursor.use {
            while (cursor.moveToNext()) {
                list.add(
                    RunEntity(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        startTimeMillis = cursor.getLong(cursor.getColumnIndexOrThrow("startTimeMillis")),
                        endTimeMillis = cursor.getLong(cursor.getColumnIndexOrThrow("endTimeMillis")),
                        durationMillis = cursor.getLong(cursor.getColumnIndexOrThrow("durationMillis")),
                        distanceMeters = cursor.getDouble(cursor.getColumnIndexOrThrow("distanceMeters")),
                        avgPaceSecPerKm = cursor.getInt(cursor.getColumnIndexOrThrow("avgPaceSecPerKm")),
                        maxSpeedMps = cursor.getDouble(cursor.getColumnIndexOrThrow("maxSpeedMps")),
                        totalSteps = cursor.getInt(cursor.getColumnIndexOrThrow("totalSteps")),
                        avgCadenceSpm = cursor.getInt(cursor.getColumnIndexOrThrow("avgCadenceSpm")),
                        elevationGainMeters = cursor.getDouble(cursor.getColumnIndexOrThrow("elevationGainMeters")),
                        caloriesBurned = cursor.getInt(cursor.getColumnIndexOrThrow("caloriesBurned")),
                        avgVerticalOscillation = cursor.getDouble(cursor.getColumnIndexOrThrow("avgVerticalOscillation")),
                        avgTemperature = cursor.getFloat(cursor.getColumnIndexOrThrow("avgTemperature")),
                        avgHumidity = cursor.getFloat(cursor.getColumnIndexOrThrow("avgHumidity")),
                        avgLightLux = cursor.getFloat(cursor.getColumnIndexOrThrow("avgLightLux")),
                        aiInsightsText = cursor.getString(cursor.getColumnIndexOrThrow("aiInsightsText")),
                        isCompleted = cursor.getInt(cursor.getColumnIndexOrThrow("isCompleted")) == 1
                    )
                )
            }
        }
        return list
    }

    fun getRunById(runId: Long): RunEntity? {
        val db = readableDatabase
        val cursor = db.query(TABLE_RUNS, null, "id = ?", arrayOf(runId.toString()), null, null, null)
        cursor.use {
            if (cursor.moveToFirst()) {
                return RunEntity(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                    startTimeMillis = cursor.getLong(cursor.getColumnIndexOrThrow("startTimeMillis")),
                    endTimeMillis = cursor.getLong(cursor.getColumnIndexOrThrow("endTimeMillis")),
                    durationMillis = cursor.getLong(cursor.getColumnIndexOrThrow("durationMillis")),
                    distanceMeters = cursor.getDouble(cursor.getColumnIndexOrThrow("distanceMeters")),
                    avgPaceSecPerKm = cursor.getInt(cursor.getColumnIndexOrThrow("avgPaceSecPerKm")),
                    maxSpeedMps = cursor.getDouble(cursor.getColumnIndexOrThrow("maxSpeedMps")),
                    totalSteps = cursor.getInt(cursor.getColumnIndexOrThrow("totalSteps")),
                    avgCadenceSpm = cursor.getInt(cursor.getColumnIndexOrThrow("avgCadenceSpm")),
                    elevationGainMeters = cursor.getDouble(cursor.getColumnIndexOrThrow("elevationGainMeters")),
                    caloriesBurned = cursor.getInt(cursor.getColumnIndexOrThrow("caloriesBurned")),
                    avgVerticalOscillation = cursor.getDouble(cursor.getColumnIndexOrThrow("avgVerticalOscillation")),
                    avgTemperature = cursor.getFloat(cursor.getColumnIndexOrThrow("avgTemperature")),
                    avgHumidity = cursor.getFloat(cursor.getColumnIndexOrThrow("avgHumidity")),
                    avgLightLux = cursor.getFloat(cursor.getColumnIndexOrThrow("avgLightLux")),
                    aiInsightsText = cursor.getString(cursor.getColumnIndexOrThrow("aiInsightsText")),
                    isCompleted = cursor.getInt(cursor.getColumnIndexOrThrow("isCompleted")) == 1
                )
            }
        }
        return null
    }

    fun getRunByIdFlow(runId: Long): Flow<RunEntity?> = kotlinx.coroutines.flow.flow {
        dbUpdatesFlow.collect {
            emit(getRunById(runId))
        }
    }.flowOn(Dispatchers.IO)

    fun insertRun(run: RunEntity): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("startTimeMillis", run.startTimeMillis)
            put("endTimeMillis", run.endTimeMillis)
            put("durationMillis", run.durationMillis)
            put("distanceMeters", run.distanceMeters)
            put("avgPaceSecPerKm", run.avgPaceSecPerKm)
            put("maxSpeedMps", run.maxSpeedMps)
            put("totalSteps", run.totalSteps)
            put("avgCadenceSpm", run.avgCadenceSpm)
            put("elevationGainMeters", run.elevationGainMeters)
            put("caloriesBurned", run.caloriesBurned)
            put("avgVerticalOscillation", run.avgVerticalOscillation)
            put("avgTemperature", run.avgTemperature)
            put("avgHumidity", run.avgHumidity)
            put("avgLightLux", run.avgLightLux)
            put("aiInsightsText", run.aiInsightsText)
            put("isCompleted", if (run.isCompleted) 1 else 0)
        }
        val id = db.insert(TABLE_RUNS, null, values)
        dbUpdatesFlow.tryEmit(Unit)
        return id
    }

    fun insertLocationPoint(point: LocationPointEntity): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("runId", point.runId)
            put("timestampMillis", point.timestampMillis)
            put("latitude", point.latitude)
            put("longitude", point.longitude)
            put("altitude", point.altitude)
            put("speedMps", point.speedMps)
            put("stepCountAtPoint", point.stepCountAtPoint)
            put("cadenceSpm", point.cadenceSpm)
            put("verticalOscillation", point.verticalOscillation)
            put("temperature", point.temperature)
            put("lightLux", point.lightLux)
        }
        return db.insert(TABLE_POINTS, null, values)
    }

    fun getLocationPointsForRun(runId: Long): List<LocationPointEntity> {
        val list = mutableListOf<LocationPointEntity>()
        val db = readableDatabase
        val cursor = db.query(TABLE_POINTS, null, "runId = ?", arrayOf(runId.toString()), null, null, "timestampMillis ASC")
        cursor.use {
            while (cursor.moveToNext()) {
                list.add(
                    LocationPointEntity(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        runId = cursor.getLong(cursor.getColumnIndexOrThrow("runId")),
                        timestampMillis = cursor.getLong(cursor.getColumnIndexOrThrow("timestampMillis")),
                        latitude = cursor.getDouble(cursor.getColumnIndexOrThrow("latitude")),
                        longitude = cursor.getDouble(cursor.getColumnIndexOrThrow("longitude")),
                        altitude = cursor.getDouble(cursor.getColumnIndexOrThrow("altitude")),
                        speedMps = cursor.getFloat(cursor.getColumnIndexOrThrow("speedMps")),
                        stepCountAtPoint = cursor.getInt(cursor.getColumnIndexOrThrow("stepCountAtPoint")),
                        cadenceSpm = cursor.getInt(cursor.getColumnIndexOrThrow("cadenceSpm")),
                        verticalOscillation = cursor.getDouble(cursor.getColumnIndexOrThrow("verticalOscillation")),
                        temperature = cursor.getFloat(cursor.getColumnIndexOrThrow("temperature")),
                        lightLux = cursor.getFloat(cursor.getColumnIndexOrThrow("lightLux"))
                    )
                )
            }
        }
        return list
    }

    fun getLocationPointsForRunFlow(runId: Long): Flow<List<LocationPointEntity>> = kotlinx.coroutines.flow.flow {
        dbUpdatesFlow.collect {
            emit(getLocationPointsForRun(runId))
        }
    }.flowOn(Dispatchers.IO)

    fun insertRunWithPoints(run: RunEntity, points: List<LocationPointEntity>): Long {
        val db = writableDatabase
        val runValues = toRunContentValues(run)
        db.beginTransaction()
        try {
            val insertedId = db.insert(TABLE_RUNS, null, runValues)
            points.forEach { point ->
                db.insert(TABLE_POINTS, null, toPointContentValues(point.copy(runId = insertedId)))
            }
            db.setTransactionSuccessful()
            dbUpdatesFlow.tryEmit(Unit)
            return insertedId
        } finally {
            db.endTransaction()
        }
    }

    fun updateRunAndTrimmedPoints(run: RunEntity, trimmedPoints: List<LocationPointEntity>) {
        val db = writableDatabase
        val runIdArg = arrayOf(run.id.toString())
        val runValues = toRunContentValues(run)
        db.beginTransaction()
        try {
            db.update(TABLE_RUNS, runValues, "id = ?", runIdArg)
            db.delete(TABLE_POINTS, "runId = ?", runIdArg)
            trimmedPoints.forEach { point ->
                db.insert(TABLE_POINTS, null, toPointContentValues(point.copy(runId = run.id)))
            }
            db.setTransactionSuccessful()
            dbUpdatesFlow.tryEmit(Unit)
        } finally {
            db.endTransaction()
        }
    }

    private fun toRunContentValues(run: RunEntity): ContentValues = ContentValues().apply {
        put("startTimeMillis", run.startTimeMillis)
        put("endTimeMillis", run.endTimeMillis)
        put("durationMillis", run.durationMillis)
        put("distanceMeters", run.distanceMeters)
        put("avgPaceSecPerKm", run.avgPaceSecPerKm)
        put("maxSpeedMps", run.maxSpeedMps)
        put("totalSteps", run.totalSteps)
        put("avgCadenceSpm", run.avgCadenceSpm)
        put("elevationGainMeters", run.elevationGainMeters)
        put("caloriesBurned", run.caloriesBurned)
        put("avgVerticalOscillation", run.avgVerticalOscillation)
        put("avgTemperature", run.avgTemperature)
        put("avgHumidity", run.avgHumidity)
        put("avgLightLux", run.avgLightLux)
        put("aiInsightsText", run.aiInsightsText)
        put("isCompleted", if (run.isCompleted) 1 else 0)
    }

    private fun toPointContentValues(point: LocationPointEntity): ContentValues = ContentValues().apply {
        put("runId", point.runId)
        put("timestampMillis", point.timestampMillis)
        put("latitude", point.latitude)
        put("longitude", point.longitude)
        put("altitude", point.altitude)
        put("speedMps", point.speedMps)
        put("stepCountAtPoint", point.stepCountAtPoint)
        put("cadenceSpm", point.cadenceSpm)
        put("verticalOscillation", point.verticalOscillation)
        put("temperature", point.temperature)
        put("lightLux", point.lightLux)
    }

    fun getRecentRuns(limit: Int): List<RunEntity> {
        return getAllRuns().take(limit)
    }

    fun deleteRunById(runId: Long) {
        val db = writableDatabase
        db.delete(TABLE_POINTS, "runId = ?", arrayOf(runId.toString()))
        db.delete(TABLE_RUNS, "id = ?", arrayOf(runId.toString()))
        dbUpdatesFlow.tryEmit(Unit)
    }

    fun updateAiInsights(runId: Long, insightsText: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("aiInsightsText", insightsText)
        }
        db.update(TABLE_RUNS, values, "id = ?", arrayOf(runId.toString()))
        dbUpdatesFlow.tryEmit(Unit)
    }
}
