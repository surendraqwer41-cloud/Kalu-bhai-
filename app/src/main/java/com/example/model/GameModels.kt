package com.example.model

enum class WorldZone(val displayName: String, val accentHex: Long) {
    LUXURY_MANSION("Luxury Mansion Zone", 0xFFFFB300),
    CITY("Garot City Zone", 0xFF1A73E8),
    VILLAGE("Garot Village Zone", 0xFF4CAF50),
    HIGHWAY("Express Highway Zone", 0xFFEF5350);

    companion object {
        fun fromPosition(x: Float, z: Float): WorldZone {
            return when {
                x <= 0f && z <= 0f -> LUXURY_MANSION
                x > 0f && z <= 0f -> CITY
                x <= 0f && z > 0f -> VILLAGE
                else -> HIGHWAY
            }
        }
    }
}

enum class LodLevel(val label: String) {
    LOD0_HIGH("LOD0"),
    LOD1_MED("LOD1"),
    LOD2_LOW("LOD2")
}

data class ChunkCoord(val cx: Int, val cz: Int) {
    val key: String get() = "chunk_${cx}_${cz}"
}

enum class VehicleType(
    val displayName: String,
    val maxSpeedMps: Float,
    val accelMps2: Float,
    val massKg: Float,
    val colorHex: Long
) {
    SPORTS_CAR("Garot Banshee GT", 34f, 18f, 1150f, 0xFFE53935),
    SUV("Garot Patriot SUV", 25f, 13f, 1950f, 0xFF263238),
    POLICE_CRUISER("Garot Police Interceptor", 31f, 16f, 1550f, 0xFF1565C0)
}

data class VehicleState(
    val id: String,
    val name: String,
    val type: VehicleType,
    val position: Vec3,
    val yawDeg: Float = 0f,
    val speedMps: Float = 0f,
    val isOccupiedByPlayer: Boolean = false,
    val isPoliceCar: Boolean = false,
    val isMissionTarget: Boolean = false,
    val isStolen: Boolean = false,
    val health: Float = 100f
)

enum class NpcRole {
    CIVILIAN,
    SHOPKEEPER,
    ENEMY,
    POLICE
}

data class NpcEntityState(
    val id: String,
    val name: String,
    val role: NpcRole,
    val position: Vec3,
    val yawDeg: Float = 0f,
    val health: Float = 100f,
    val isDefeated: Boolean = false,
    val homePosition: Vec3 = position
)

enum class MissionType(val label: String) {
    COLLECT_PROTECTION_MONEY("Collect Protection Money"),
    HIGHWAY_CAR_CHASE("Highway Car Chase"),
    MANSION_DEFENSE("Mansion Defense")
}

enum class MissionStatus {
    AVAILABLE,
    ACTIVE,
    COMPLETED,
    FAILED
}

data class MissionCheckpoint(
    val id: String,
    val label: String,
    val position: Vec3,
    val isDone: Boolean = false
)

data class MissionDefinition(
    val id: String,
    val title: String,
    val description: String,
    val type: MissionType,
    val zone: WorldZone,
    val rewardCash: Int,
    val targetCount: Int,
    val progressCount: Int = 0,
    val status: MissionStatus = MissionStatus.AVAILABLE,
    val checkpoints: List<MissionCheckpoint> = emptyList()
)

enum class RadioStation(val title: String, val freq: String) {
    OFF("Radio Off", "---"),
    GAROT_FM("Garot FM — Desi Hip-Hop", "104.5"),
    MANSION_BEATS("Mansion Luxury Beats", "98.3"),
    HIGHWAY_SYNTH("Highway Nightdrive", "101.7"),
    GAROT_NEWS("Garot City Talk", "89.1")
}

data class WorldPlayerState(
    val position: Vec3 = Vec3(-32f, 0f, -24f),
    val yawDeg: Float = 180f,
    val verticalVel: Float = 0f,
    val isGrounded: Boolean = true,
    val isRunning: Boolean = false,
    val isPunching: Boolean = false,
    val punchTimer: Float = 0f,
    val health: Int = 100,
    val armor: Int = 50,
    val cash: Int = 5000,
    val wantedStars: Int = 0,
    val wantedDecayTimer: Float = 0f,
    val drivingVehicleId: String? = null,
    val nearbyVehicleId: String? = null,
    val nearbyVehicleName: String? = null,
    val radioStation: RadioStation = RadioStation.OFF,
    val isHornActive: Boolean = false
)

data class WorldTelemetry(
    val currentZone: WorldZone = WorldZone.LUXURY_MANSION,
    val activeChunkCount: Int = 0,
    val culledChunksCount: Int = 0,
    val activeLodLabel: String = "LOD0",
    val activePoliceCount: Int = 0,
    val vehicleSpeedKmh: Int = 0,
    val hornPulseCount: Int = 0
)
