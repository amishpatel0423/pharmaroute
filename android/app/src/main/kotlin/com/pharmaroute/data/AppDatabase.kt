package com.pharmaroute.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Stop::class, StopEvent::class, OutboxEvent::class, RouteMeta::class, RouteGeometry::class, DeliveryRecord::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun stopDao(): StopDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "pharmaroute.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()

        /** v3 adds delivery_history: past days kept after "Clear day" and backed up to Drive. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `delivery_history` (`id` TEXT NOT NULL, `day` TEXT NOT NULL, `address` TEXT NOT NULL, " +
                        "`label` TEXT, `status` TEXT NOT NULL, `failReason` TEXT, `completedAt` INTEGER NOT NULL, " +
                        "`codAmountCents` INTEGER, `distanceMeters` INTEGER, `source` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_delivery_history_day` ON `delivery_history` (`day`)")
            }
        }

        /** v2 adds the route_geometry table for the in-app map. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `route_geometry` (`routeId` INTEGER NOT NULL, `segmentIndex` INTEGER NOT NULL, " +
                        "`toStopId` TEXT, `polyline` TEXT, `distanceMeters` INTEGER, `durationSec` INTEGER, " +
                        "`fromLat` REAL, `fromLng` REAL, PRIMARY KEY(`routeId`, `segmentIndex`))",
                )
            }
        }
    }
}
