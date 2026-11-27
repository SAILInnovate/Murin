package app.waymark.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A recorded activity. `endedAt == null` means it was still being recorded (or the app was killed). */
@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val distanceM: Double = 0.0,
    val movingMs: Long = 0,
    val elapsedMs: Long = 0,
    val ascentM: Double = 0.0,
    val descentM: Double = 0.0,
    val maxEleM: Double? = null,
    val pointCount: Int = 0,
)

@Entity(
    tableName = "track_points",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("trackId")],
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val lat: Double,
    val lon: Double,
    val ele: Double?,
    val timeMs: Long,
    val accuracyM: Float?,
)

@Entity(tableName = "routes")
data class RouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val distanceM: Double = 0.0,
    val ascentM: Double = 0.0,
    val descentM: Double = 0.0,
    /** true if the line follows paths, false if it is straight lines between the points. */
    val snapped: Boolean = false,
)

/** `anchor` marks the points the user tapped; the rest are the path geometry between them. */
@Entity(
    tableName = "route_points",
    foreignKeys = [ForeignKey(RouteEntity::class, ["id"], ["routeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("routeId")],
)
data class RoutePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routeId: Long,
    val idx: Int,
    val lat: Double,
    val lon: Double,
    val ele: Double?,
    val anchor: Boolean,
)

/** A place the user saved: a gate, a parking spot, a viewpoint, a hazard... shown on the map and exportable as a GPX waypoint. */
@Entity(tableName = "pins", indices = [Index("createdAt")])
data class PinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val note: String = "",
    /** a [PinCategory] id */
    val category: String = "place",
    val lat: Double,
    val lon: Double,
    val ele: Double? = null,
    val createdAt: Long,
)
