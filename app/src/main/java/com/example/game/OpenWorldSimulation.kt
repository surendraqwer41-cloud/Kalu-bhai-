package com.example.game

import com.example.model.MissionDefinition
import com.example.model.MissionStatus
import com.example.model.MissionType
import com.example.model.NpcEntityState
import com.example.model.NpcRole
import com.example.model.RadioStation
import com.example.model.Vec3
import com.example.model.VehicleState
import com.example.model.VehicleType
import com.example.model.WorldPlayerState
import com.example.model.WorldZone
import com.example.physics.BulletPhysicsWorld
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Core GTA 5-style open-world runtime simulation for "Kalu Bhai: Garot City":
 * - Third-person player walk/run/jump/punch controller
 * - Sports Car & SUV entry/exit + JBullet physics driving + horn + radio
 * - 3 Playable Missions (Protection Money, Highway Car Chase, Mansion Defense)
 * - Wanted Stars (1-5) & Police AI pursuit
 */
class OpenWorldSimulation(
    private val physicsWorld: BulletPhysicsWorld,
    private val audioEngine: WorldAudioEngine
) {
    data class SimulationEvent(
        val logTag: String,
        val logMessage: String,
        val banner: String? = null
    )

    var player = WorldPlayerState()
        private set

    val vehicles = mutableListOf<VehicleState>()
    val npcs = mutableListOf<NpcEntityState>()
    var activeMission: MissionDefinition? = null
        private set

    private var policeSpawnCooldown = 0f
    private var policeAttackCooldown = 0f
    private var hornCount = 0

    init {
        resetWorldEntities()
    }

    fun resetWorldEntities() {
        player = WorldPlayerState(
            position = Vec3(-45f, 0f, -26f), // Right in front of Kalu Bhai's Luxury Mansion gate!
            yawDeg = 180f,
            health = 100,
            cash = 5000,
            wantedStars = 0
        )

        vehicles.clear()
        vehicles.addAll(
            listOf(
                VehicleState(
                    id = "veh_sports_mansion",
                    name = "Garot Banshee GT",
                    type = VehicleType.SPORTS_CAR,
                    position = Vec3(-39f, 0f, -31f),
                    yawDeg = 180f
                ),
                VehicleState(
                    id = "veh_suv_mansion",
                    name = "Garot Patriot SUV",
                    type = VehicleType.SUV,
                    position = Vec3(-51f, 0f, -31f),
                    yawDeg = 180f
                ),
                VehicleState(
                    id = "veh_sports_city",
                    name = "City Sports Coupe",
                    type = VehicleType.SPORTS_CAR,
                    position = Vec3(95f, 0f, -95f),
                    yawDeg = 90f,
                    isStolen = false
                ),
                VehicleState(
                    id = "veh_suv_village",
                    name = "Village 4x4 SUV",
                    type = VehicleType.SUV,
                    position = Vec3(-115f, 0f, 95f),
                    yawDeg = 0f
                )
            )
        )

        npcs.clear()
        npcs.addAll(
            listOf(
                NpcEntityState("npc_shop_1", "Ramesh (Electronics)", NpcRole.SHOPKEEPER, Vec3(110f, 0f, -110f)),
                NpcEntityState("npc_shop_2", "Vikram (Gold Mart)", NpcRole.SHOPKEEPER, Vec3(240f, 0f, -190f)),
                NpcEntityState("npc_shop_3", "Suresh (Motors)", NpcRole.SHOPKEEPER, Vec3(360f, 0f, -120f)),
                NpcEntityState("npc_civ_1", "City Pedestrian", NpcRole.CIVILIAN, Vec3(65f, 0f, -50f)),
                NpcEntityState("npc_civ_2", "Village Farmer", NpcRole.CIVILIAN, Vec3(-80f, 0f, 75f)),
                NpcEntityState("npc_civ_3", "Mansion Guard", NpcRole.CIVILIAN, Vec3(-38f, 0f, -40f))
            )
        )

        physicsWorld.syncVehicleBodies(vehicles)
    }

    fun startMission(mission: MissionDefinition): SimulationEvent {
        // Remove previous mission enemies / chase cars
        npcs.removeAll { it.role == NpcRole.ENEMY }
        vehicles.removeAll { it.isMissionTarget }

        val preparedCheckpoints = mission.checkpoints.map { it.copy(isDone = false) }
        val active = mission.copy(
            status = MissionStatus.ACTIVE,
            progressCount = 0,
            checkpoints = preparedCheckpoints
        )
        activeMission = active

        when (mission.type) {
            MissionType.COLLECT_PROTECTION_MONEY -> {
                // Place player near city road if far or keep current pos with clear guidance
            }
            MissionType.HIGHWAY_CAR_CHASE -> {
                vehicles.add(
                    VehicleState(
                        id = "veh_chase_target",
                        name = "Syndicate Getaway Car",
                        type = VehicleType.SPORTS_CAR,
                        position = Vec3(140f, 0f, 175f),
                        yawDeg = 90f,
                        speedMps = 19f,
                        isMissionTarget = true
                    )
                )
                physicsWorld.syncVehicleBodies(vehicles)
            }
            MissionType.MANSION_DEFENSE -> {
                val waveCount = mission.targetCount.coerceIn(1, 8)
                for (i in 0 until waveCount) {
                    val angle = (i * 0.7f) - 1.2f
                    npcs.add(
                        NpcEntityState(
                            id = "enemy_raider_$i",
                            name = "Syndicate Raider ${i + 1}",
                            role = NpcRole.ENEMY,
                            position = Vec3(-45f + sin(angle) * 28f, 0f, -10f + cos(angle) * 14f),
                            health = 60f
                        )
                    )
                }
            }
        }

        return SimulationEvent(
            logTag = "MISSION",
            logMessage = "Started mission: ${active.title} (${active.zone.displayName})",
            banner = "Mission Started: ${active.title}"
        )
    }

    fun jump(): Boolean {
        if (player.drivingVehicleId != null || !player.isGrounded) return false
        player = player.copy(verticalVel = 7.4f, isGrounded = false)
        return true
    }

    fun setRunning(running: Boolean) {
        player = player.copy(isRunning = running)
    }

    fun punch(): SimulationEvent? {
        if (player.drivingVehicleId != null) return null
        player = player.copy(isPunching = true, punchTimer = 0.35f)

        val fwdX = sin(Math.toRadians(player.yawDeg.toDouble())).toFloat()
        val fwdZ = cos(Math.toRadians(player.yawDeg.toDouble())).toFloat()
        val hitCenter = Vec3(player.position.x + fwdX * 1.4f, 0f, player.position.z + fwdZ * 1.4f)

        var hitEvent: SimulationEvent? = null
        for (i in npcs.indices) {
            val npc = npcs[i]
            if (npc.isDefeated) continue
            if (distXZ(hitCenter, npc.position) <= 2.6f) {
                val newHp = (npc.health - 35f).coerceAtLeast(0f)
                val defeated = newHp <= 0f
                npcs[i] = npc.copy(health = newHp, isDefeated = defeated)

                if (npc.role == NpcRole.ENEMY && defeated) {
                    hitEvent = advanceMansionDefense()
                } else if (npc.role == NpcRole.CIVILIAN || npc.role == NpcRole.POLICE || npc.role == NpcRole.SHOPKEEPER) {
                    hitEvent = addWantedCrime(if (npc.role == NpcRole.POLICE) 2 else 1, "Assaulted ${npc.name}")
                } else {
                    hitEvent = SimulationEvent("COMBAT", "Punched ${npc.name} (HP ${newHp.toInt()})")
                }
                break
            }
        }
        return hitEvent
    }

    fun toggleDriveNearestVehicle(): SimulationEvent? {
        val currentCarId = player.drivingVehicleId
        if (currentCarId != null) {
            // Exit car next to driver door
            val idx = vehicles.indexOfFirst { it.id == currentCarId }
            if (idx >= 0) {
                val car = vehicles[idx]
                vehicles[idx] = car.copy(isOccupiedByPlayer = false, speedMps = 0f)
                val sideRad = Math.toRadians((car.yawDeg - 90f).toDouble())
                val exitPos = Vec3(
                    car.position.x + sin(sideRad).toFloat() * 2.4f,
                    0f,
                    car.position.z + cos(sideRad).toFloat() * 2.4f
                )
                player = player.copy(
                    drivingVehicleId = null,
                    position = exitPos,
                    yawDeg = car.yawDeg,
                    isHornActive = false
                )
                return SimulationEvent("VEHICLE", "Exited ${car.name}")
            }
            player = player.copy(drivingVehicleId = null)
            return null
        }

        val nearId = player.nearbyVehicleId ?: return SimulationEvent("VEHICLE", "Move closer to a Sports Car or SUV to drive")
        val idx = vehicles.indexOfFirst { it.id == nearId }
        if (idx < 0) return null
        val car = vehicles[idx]
        vehicles[idx] = car.copy(isOccupiedByPlayer = true)
        player = player.copy(
            drivingVehicleId = car.id,
            position = car.position,
            yawDeg = car.yawDeg,
            isRunning = false
        )

        // Stealing city/police vehicles triggers Wanted Stars!
        if ((car.isPoliceCar || car.id == "veh_sports_city" || car.id == "veh_suv_village") && !car.isStolen) {
            vehicles[idx] = vehicles[idx].copy(isStolen = true)
            return addWantedCrime(if (car.isPoliceCar) 2 else 1, "Grand Theft Auto: ${car.name}")
        }
        return SimulationEvent("VEHICLE", "Driving ${car.name} (Horn & Radio active)")
    }

    fun honkHorn() {
        if (player.drivingVehicleId == null) return
        hornCount++
        audioEngine.playHornBurst()
    }

    fun cycleRadio(): SimulationEvent {
        val all = RadioStation.entries
        val next = all[(player.radioStation.ordinal + 1) % all.size]
        player = player.copy(radioStation = next)
        audioEngine.setRadioStation(next)
        return SimulationEvent("RADIO", "Tuned to ${next.title}", banner = "Radio: ${next.title}")
    }

    fun step(
        dt: Float,
        joyX: Float,
        joyY: Float,
        cameraYawDeg: Float
    ): List<SimulationEvent> {
        val events = mutableListOf<SimulationEvent>()

        if (player.punchTimer > 0f) {
            val rem = (player.punchTimer - dt).coerceAtLeast(0f)
            player = player.copy(punchTimer = rem, isPunching = rem > 0f)
        }

        // 1. Player on-foot or Driving Vehicle movement
        val drivingId = player.drivingVehicleId
        if (drivingId != null) {
            val vIdx = vehicles.indexOfFirst { it.id == drivingId }
            if (vIdx >= 0) {
                val car = vehicles[vIdx]
                // joyY > 0 means forward stick up, joyX > 0 means steer right
                val throttle = joyY.coerceIn(-1f, 1f)
                val steer = joyX.coerceIn(-1f, 1f)
                var speed = car.speedMps
                speed += if (kotlin.math.abs(throttle) > 0.05f) {
                    throttle * car.type.accelMps2 * dt
                } else {
                    -speed * 1.8f * dt // natural drag
                }
                speed = speed.coerceIn(-car.type.maxSpeedMps * 0.45f, car.type.maxSpeedMps)

                var yaw = car.yawDeg
                if (kotlin.math.abs(speed) > 0.6f && kotlin.math.abs(steer) > 0.05f) {
                    val dirSign = if (speed >= 0f) 1f else -1f
                    yaw = (yaw - steer * dirSign * 98f * dt) % 360f
                }

                physicsWorld.applyVehicleControl(car.id, yaw, speed)
                vehicles[vIdx] = car.copy(yawDeg = yaw, speedMps = speed)
            }
        } else {
            // Third-person on-foot controller relative to camera yaw
            val mag = sqrt(joyX * joyX + joyY * joyY).coerceAtMost(1f)
            var nextPos = player.position
            var nextYaw = player.yawDeg

            if (mag > 0.08f) {
                val camRad = Math.toRadians(cameraYawDeg.toDouble())
                val camFwdX = -sin(camRad).toFloat()
                val camFwdZ = -cos(camRad).toFloat()
                val camRightX = cos(camRad).toFloat()
                val camRightZ = -sin(camRad).toFloat()

                val moveX = camRightX * joyX + camFwdX * joyY
                val moveZ = camRightZ * joyX + camFwdZ * joyY
                val moveLen = sqrt(moveX * moveX + moveZ * moveZ).coerceAtLeast(1e-4f)
                val nx = moveX / moveLen
                val nz = moveZ / moveLen

                val moveSpeed = if (player.isRunning) 11.5f else 5.2f
                nextPos = Vec3(
                    (nextPos.x + nx * moveSpeed * mag * dt).coerceIn(-985f, 985f),
                    nextPos.y,
                    (nextPos.z + nz * moveSpeed * mag * dt).coerceIn(-985f, 985f)
                )
                nextYaw = Math.toDegrees(atan2(nx.toDouble(), nz.toDouble())).toFloat()
            }

            // Gravity & jump
            var vy = player.verticalVel
            var py = nextPos.y
            var grounded = player.isGrounded
            if (!grounded || vy > 0f) {
                vy -= 19.6f * dt
                py += vy * dt
                if (py <= 0f) {
                    py = 0f
                    vy = 0f
                    grounded = true
                }
            }

            player = player.copy(
                position = nextPos.copy(y = py),
                yawDeg = nextYaw,
                verticalVel = vy,
                isGrounded = grounded
            )
        }

        // 2. AI Vehicles (Chase target + Police Cruisers)
        for (i in vehicles.indices) {
            val v = vehicles[i]
            if (v.isOccupiedByPlayer) continue

            if (v.isMissionTarget) {
                // Fleeing car loops around Highway Zone
                val targetAngle = Math.toRadians(v.yawDeg.toDouble())
                val speed = 17.5f
                val nx = (v.position.x + sin(targetAngle).toFloat() * speed * dt)
                val nz = (v.position.z + cos(targetAngle).toFloat() * speed * dt)
                var nextYaw = v.yawDeg
                if (nx > 440f || nx < 75f || nz > 440f || nz < 75f) {
                    nextYaw = (nextYaw + 75f * dt) % 360f
                }
                physicsWorld.applyVehicleControl(v.id, nextYaw, speed)
                vehicles[i] = v.copy(yawDeg = nextYaw, speedMps = speed)
            } else if (v.isPoliceCar && player.wantedStars > 0) {
                // Police Cruiser steers toward Kalu Bhai!
                val dx = player.position.x - v.position.x
                val dz = player.position.z - v.position.z
                val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
                val chaseYaw = Math.toDegrees(atan2(dx.toDouble(), dz.toDouble())).toFloat()
                val speed = if (dist > 6.5f) (16f + player.wantedStars * 2.2f) else 0f
                physicsWorld.applyVehicleControl(v.id, chaseYaw, speed)
                vehicles[i] = v.copy(yawDeg = chaseYaw, speedMps = speed)
            } else {
                physicsWorld.applyVehicleControl(v.id, v.yawDeg, 0f)
            }
        }

        // Step JBullet Vehicle Physics World & sync positions
        val updatedVehPositions = physicsWorld.stepVehiclesWorld(dt)
        for (i in vehicles.indices) {
            val v = vehicles[i]
            val p = updatedVehPositions[v.id]
            if (p != null) {
                vehicles[i] = v.copy(position = p)
                if (v.id == player.drivingVehicleId) {
                    player = player.copy(position = p, yawDeg = v.yawDeg)
                }
            }
        }

        // Check nearby vehicle for Enter button
        if (player.drivingVehicleId == null) {
            val nearest = vehicles.minByOrNull { distXZ(player.position, it.position) }
            if (nearest != null && distXZ(player.position, nearest.position) <= 5.5f) {
                player = player.copy(nearbyVehicleId = nearest.id, nearbyVehicleName = nearest.name)
            } else {
                player = player.copy(nearbyVehicleId = null, nearbyVehicleName = null)
            }
        }

        // 3. Vehicle impacts with NPCs (ramming civilians/enemies)
        val activeCar = vehicles.firstOrNull { it.id == player.drivingVehicleId }
        if (activeCar != null && kotlin.math.abs(activeCar.speedMps) > 5.5f) {
            for (i in npcs.indices) {
                val npc = npcs[i]
                if (npc.isDefeated) continue
                if (distXZ(activeCar.position, npc.position) < 2.8f) {
                    npcs[i] = npc.copy(health = 0f, isDefeated = true)
                    if (npc.role == NpcRole.ENEMY) {
                        advanceMansionDefense()?.let { events.add(it) }
                    } else {
                        events.add(addWantedCrime(1, "Hit ${npc.name} with vehicle!"))
                    }
                }
            }
        }

        // 4. NPC AI (Enemies attack mansion/player, Police pursue wanted player)
        updateNpcAndPoliceAi(dt, events)

        // 5. Mission objective checks
        updateMissionProgress(events)

        return events
    }

    private fun updateNpcAndPoliceAi(dt: Float, events: MutableList<SimulationEvent>) {
        // Spawn Police Cruisers / Officers based on Wanted Stars (1-5)
        if (player.wantedStars > 0) {
            val desiredPolice = player.wantedStars.coerceIn(1, 5)
            val currentPoliceCruisers = vehicles.count { it.isPoliceCar }
            policeSpawnCooldown -= dt
            if (currentPoliceCruisers < desiredPolice.coerceAtMost(3) && policeSpawnCooldown <= 0f) {
                policeSpawnCooldown = 4.5f
                val angle = (currentPoliceCruisers * 2.1f)
                val spawnPos = Vec3(
                    (player.position.x + cos(angle) * 42f).coerceIn(-960f, 960f),
                    0f,
                    (player.position.z + sin(angle) * 42f).coerceIn(-960f, 960f)
                )
                val pid = "veh_police_${System.currentTimeMillis() % 10000}_$currentPoliceCruisers"
                vehicles.add(
                    VehicleState(
                        id = pid,
                        name = "Police Interceptor",
                        type = VehicleType.POLICE_CRUISER,
                        position = spawnPos,
                        isPoliceCar = true
                    )
                )
                npcs.add(
                    NpcEntityState(
                        id = "npc_cop_$pid",
                        name = "Garot Police Officer",
                        role = NpcRole.POLICE,
                        position = Vec3(spawnPos.x + 2f, 0f, spawnPos.z)
                    )
                )
                physicsWorld.syncVehicleBodies(vehicles)
                events.add(SimulationEvent("POLICE", "Police dispatch incoming (${player.wantedStars}★ Wanted)!"))
            }

            // Wanted decay when far from all police
            val closestCopDist = (vehicles.filter { it.isPoliceCar }.map { distXZ(player.position, it.position) } +
                npcs.filter { it.role == NpcRole.POLICE && !it.isDefeated }.map { distXZ(player.position, it.position) })
                .minOrNull() ?: 999f

            if (closestCopDist > 65f) {
                val decay = player.wantedDecayTimer + dt
                if (decay >= 12f) {
                    val nextStars = (player.wantedStars - 1).coerceAtLeast(0)
                    player = player.copy(wantedStars = nextStars, wantedDecayTimer = 0f)
                    if (nextStars == 0) {
                        vehicles.removeAll { it.isPoliceCar }
                        npcs.removeAll { it.role == NpcRole.POLICE }
                        physicsWorld.syncVehicleBodies(vehicles)
                        events.add(SimulationEvent("POLICE", "Wanted level cleared!", banner = "Evaded Police!"))
                    }
                } else {
                    player = player.copy(wantedDecayTimer = decay)
                }
            } else {
                player = player.copy(wantedDecayTimer = 0f)
            }
        }

        policeAttackCooldown = (policeAttackCooldown - dt).coerceAtLeast(0f)

        for (i in npcs.indices) {
            val npc = npcs[i]
            if (npc.isDefeated) continue

            if (npc.role == NpcRole.ENEMY || (npc.role == NpcRole.POLICE && player.wantedStars > 0)) {
                val dx = player.position.x - npc.position.x
                val dz = player.position.z - npc.position.z
                val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
                val yaw = Math.toDegrees(atan2(dx.toDouble(), dz.toDouble())).toFloat()
                val speed = if (npc.role == NpcRole.POLICE) 5.5f else 4.2f
                val nextPos = if (dist > 2.2f && dist < 140f) {
                    Vec3(npc.position.x + (dx / dist) * speed * dt, 0f, npc.position.z + (dz / dist) * speed * dt)
                } else npc.position

                npcs[i] = npc.copy(position = nextPos, yawDeg = yaw)

                if (dist <= 2.6f && policeAttackCooldown <= 0f) {
                    policeAttackCooldown = 1.4f
                    val dmg = if (npc.role == NpcRole.POLICE) 8 else 6
                    val hp = (player.health - dmg).coerceAtLeast(0)
                    if (hp == 0) {
                        // Wasted -> respawn at Kalu Bhai Mansion with medical fee
                        player = player.copy(
                            health = 100,
                            cash = (player.cash - 500).coerceAtLeast(0),
                            wantedStars = 0,
                            drivingVehicleId = null,
                            position = Vec3(-45f, 0f, -26f)
                        )
                        vehicles.removeAll { it.isPoliceCar }
                        npcs.removeAll { it.role == NpcRole.POLICE }
                        physicsWorld.syncVehicleBodies(vehicles)
                        events.add(SimulationEvent("WASTED", "Respawned at Kalu Bhai Mansion (-$500)", banner = "WASTED! Respawned at Mansion"))
                        break
                    } else {
                        player = player.copy(health = hp)
                    }
                }
            }
        }
    }

    private fun updateMissionProgress(events: MutableList<SimulationEvent>) {
        val m = activeMission ?: return
        if (m.status != MissionStatus.ACTIVE) return

        when (m.type) {
            MissionType.COLLECT_PROTECTION_MONEY -> {
                var changed = false
                val updatedCps = m.checkpoints.map { cp ->
                    if (!cp.isDone && distXZ(player.position, cp.position) <= 6.5f) {
                        changed = true
                        player = player.copy(cash = player.cash + 1500)
                        events.add(SimulationEvent("MISSION", "Collected $1,500 protection money from ${cp.label}!", banner = "+$1,500 Collected!"))
                        cp.copy(isDone = true)
                    } else cp
                }
                if (changed) {
                    val doneCount = updatedCps.count { it.isDone }
                    val completed = doneCount >= m.targetCount.coerceAtMost(updatedCps.size)
                    activeMission = m.copy(
                        checkpoints = updatedCps,
                        progressCount = doneCount,
                        status = if (completed) MissionStatus.COMPLETED else MissionStatus.ACTIVE
                    )
                    if (completed) {
                        player = player.copy(cash = player.cash + m.rewardCash)
                        events.add(SimulationEvent("MISSION", "MISSION PASSED! +$${m.rewardCash}", banner = "MISSION PASSED: +$${m.rewardCash}"))
                    }
                }
            }
            MissionType.HIGHWAY_CAR_CHASE -> {
                val targetCar = vehicles.firstOrNull { it.isMissionTarget }
                if (targetCar != null && player.drivingVehicleId != null && distXZ(player.position, targetCar.position) <= 6.0f) {
                    vehicles.removeAll { it.isMissionTarget }
                    physicsWorld.syncVehicleBodies(vehicles)
                    player = player.copy(cash = player.cash + m.rewardCash)
                    activeMission = m.copy(progressCount = 1, status = MissionStatus.COMPLETED)
                    events.add(SimulationEvent("MISSION", "Syndicate getaway intercepted! MISSION PASSED +$${m.rewardCash}", banner = "MISSION PASSED: +$${m.rewardCash}"))
                }
            }
            MissionType.MANSION_DEFENSE -> {
                // Handled via enemy defeats in punch() and vehicle ramming
            }
        }
    }

    private fun advanceMansionDefense(): SimulationEvent? {
        val m = activeMission ?: return null
        if (m.type != MissionType.MANSION_DEFENSE || m.status != MissionStatus.ACTIVE) return null
        val defeated = npcs.count { it.role == NpcRole.ENEMY && it.isDefeated }
        val completed = defeated >= m.targetCount
        activeMission = m.copy(
            progressCount = defeated,
            status = if (completed) MissionStatus.COMPLETED else MissionStatus.ACTIVE
        )
        return if (completed) {
            player = player.copy(cash = player.cash + m.rewardCash)
            SimulationEvent("MISSION", "Mansion defended! MISSION PASSED +$${m.rewardCash}", banner = "MISSION PASSED: +$${m.rewardCash}")
        } else {
            SimulationEvent("MISSION", "Raider defeated ($defeated/${m.targetCount})")
        }
    }

    private fun addWantedCrime(deltaStars: Int, reason: String): SimulationEvent {
        val next = (player.wantedStars + deltaStars).coerceIn(1, 5)
        player = player.copy(wantedStars = next, wantedDecayTimer = 0f)
        return SimulationEvent("WANTED", "$reason -> Wanted ${next}★", banner = "WANTED ${"★".repeat(next)}")
    }

    fun getHornPulseCount(): Int = hornCount

    private fun distXZ(a: Vec3, b: Vec3): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }
}
