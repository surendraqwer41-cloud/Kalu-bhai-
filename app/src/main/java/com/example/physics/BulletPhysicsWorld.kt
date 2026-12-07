package com.example.physics

import com.bulletphysics.collision.broadphase.DbvtBroadphase
import com.bulletphysics.collision.dispatch.CollisionDispatcher
import com.bulletphysics.collision.dispatch.DefaultCollisionConfiguration
import com.bulletphysics.collision.shapes.BoxShape
import com.bulletphysics.collision.shapes.StaticPlaneShape
import com.bulletphysics.dynamics.DiscreteDynamicsWorld
import com.bulletphysics.dynamics.RigidBody
import com.bulletphysics.dynamics.RigidBodyConstructionInfo
import com.bulletphysics.dynamics.constraintsolver.SequentialImpulseConstraintSolver
import com.bulletphysics.linearmath.DefaultMotionState
import com.bulletphysics.linearmath.Transform
import com.example.model.SceneObjectNode
import com.example.model.SceneObjectType
import com.example.model.Vec3
import javax.vecmath.Matrix4f
import javax.vecmath.Quat4f
import javax.vecmath.Vector3f
import kotlin.math.asin
import kotlin.math.atan2

/**
 * Bullet Physics integration (JBullet) providing real-time rigidbody dynamics
 * and static ground plane collision for imported 3D models.
 */
class BulletPhysicsWorld {

    private val collisionConfig = DefaultCollisionConfiguration()
    private val dispatcher = CollisionDispatcher(collisionConfig)
    private val broadphase = DbvtBroadphase()
    private val solver = SequentialImpulseConstraintSolver()

    private val dynamicsWorld = DiscreteDynamicsWorld(
        dispatcher,
        broadphase,
        solver,
        collisionConfig
    ).apply {
        setGravity(Vector3f(0f, -9.81f, 0f))
    }

    private var groundBody: RigidBody? = null
    private val dynamicBodies = mutableMapOf<String, RigidBody>()

    init {
        initGroundPlane()
    }

    private fun initGroundPlane() {
        val groundShape = StaticPlaneShape(Vector3f(0f, 1f, 0f), 0f)
        val groundTransform = Transform().apply { setIdentity() }
        val motionState = DefaultMotionState(groundTransform)
        val info = RigidBodyConstructionInfo(0f, motionState, groundShape, Vector3f(0f, 0f, 0f))
        val body = RigidBody(info).apply {
            restitution = 0.2f
            friction = 0.75f
        }
        dynamicsWorld.addRigidBody(body)
        groundBody = body
    }

    fun syncObjects(objects: List<SceneObjectNode>) {
        val activeIds = objects
            .filter { it.type == SceneObjectType.MESH && it.physics.hasMeshCollider && it.isChecked }
            .map { it.id }
            .toSet()

        // Remove stale bodies
        val toRemove = dynamicBodies.keys.filter { it !in activeIds }
        toRemove.forEach { id ->
            dynamicBodies.remove(id)?.let { dynamicsWorld.removeRigidBody(it) }
        }

        // Add or update active bodies
        objects.filter { it.id in activeIds }.forEach { node ->
            if (!dynamicBodies.containsKey(node.id)) {
                addBodyForObject(node)
            }
        }
    }

    fun resetBodiesToSceneTransforms(objects: List<SceneObjectNode>) {
        objects.forEach { node ->
            val body = dynamicBodies[node.id] ?: return@forEach
            val transform = toBulletTransform(node)
            body.setWorldTransform(transform)
            body.motionState.setWorldTransform(transform)
            body.setLinearVelocity(Vector3f(0f, 0f, 0f))
            body.setAngularVelocity(Vector3f(0f, 0f, 0f))
            body.clearForces()
            body.activate(true)
        }
    }

    fun addBodyForObject(node: SceneObjectNode) {
        dynamicBodies.remove(node.id)?.let { dynamicsWorld.removeRigidBody(it) }

        val halfExtents = Vector3f(
            (0.55f * node.transform.scale.x).coerceAtLeast(0.1f),
            (0.55f * node.transform.scale.y).coerceAtLeast(0.1f),
            (0.55f * node.transform.scale.z).coerceAtLeast(0.1f)
        )
        val shape = BoxShape(halfExtents)
        val mass = if (node.physics.isStatic || !node.physics.hasRigidBody) 0f else node.physics.mass.coerceAtLeast(0.1f)
        val inertia = Vector3f(0f, 0f, 0f)
        if (mass > 0f) {
            shape.calculateLocalInertia(mass, inertia)
        }

        val startTransform = toBulletTransform(node)
        // Offset center so box rests cleanly on y = 0 when placed at y = 0
        startTransform.origin.y += halfExtents.y

        val motionState = DefaultMotionState(startTransform)
        val info = RigidBodyConstructionInfo(mass, motionState, shape, inertia)
        val body = RigidBody(info).apply {
            restitution = node.physics.restitution
            friction = node.physics.friction
        }
        dynamicsWorld.addRigidBody(body)
        dynamicBodies[node.id] = body
    }

    fun updateBodyTransformFromEditor(node: SceneObjectNode) {
        val body = dynamicBodies[node.id] ?: return
        val t = toBulletTransform(node)
        t.origin.y += (0.55f * node.transform.scale.y).coerceAtLeast(0.1f)
        body.setWorldTransform(t)
        body.motionState.setWorldTransform(t)
        body.setLinearVelocity(Vector3f(0f, 0f, 0f))
        body.setAngularVelocity(Vector3f(0f, 0f, 0f))
        body.activate(true)
    }

    fun stepSimulation(deltaSeconds: Float): Map<String, Pair<Vec3, Vec3>> {
        dynamicsWorld.stepSimulation(deltaSeconds.coerceIn(0.001f, 0.05f), 4)
        val updates = mutableMapOf<String, Pair<Vec3, Vec3>>()
        val outTransform = Transform()
        val rotQuat = Quat4f()

        dynamicBodies.forEach { (id, body) ->
            if (!body.isStaticObject) {
                body.motionState.getWorldTransform(outTransform)
                outTransform.getRotation(rotQuat)
                val euler = quatToEulerDeg(rotQuat)
                val halfY = (body.collisionShape as? BoxShape)?.let {
                    val v = Vector3f()
                    it.getHalfExtentsWithoutMargin(v)
                    v.y
                } ?: 0.55f
                val pos = Vec3(
                    outTransform.origin.x,
                    (outTransform.origin.y - halfY).coerceAtLeast(0f),
                    outTransform.origin.z
                )
                updates[id] = Pair(pos, euler)
            }
        }
        return updates
    }

    private fun toBulletTransform(node: SceneObjectNode): Transform {
        val t = Transform()
        val mat = Matrix4f()
        mat.setIdentity()
        val yaw = Math.toRadians(node.transform.rotation.y.toDouble()).toFloat()
        val pitch = Math.toRadians(node.transform.rotation.x.toDouble()).toFloat()
        val roll = Math.toRadians(node.transform.rotation.z.toDouble()).toFloat()
        val q = eulerToQuat(pitch, yaw, roll)
        t.setIdentity()
        t.origin.set(node.transform.position.x, node.transform.position.y, node.transform.position.z)
        t.setRotation(q)
        return t
    }

    private fun eulerToQuat(pitch: Float, yaw: Float, roll: Float): Quat4f {
        val cy = kotlin.math.cos(yaw * 0.5f)
        val sy = kotlin.math.sin(yaw * 0.5f)
        val cp = kotlin.math.cos(pitch * 0.5f)
        val sp = kotlin.math.sin(pitch * 0.5f)
        val cr = kotlin.math.cos(roll * 0.5f)
        val sr = kotlin.math.sin(roll * 0.5f)
        return Quat4f(
            sr * cp * cy - cr * sp * sy,
            cr * sp * cy + sr * cp * sy,
            cr * cp * sy - sr * sp * cy,
            cr * cp * cy + sr * sp * sy
        )
    }

    private fun quatToEulerDeg(q: Quat4f): Vec3 {
        val sinrCosp = 2f * (q.w * q.x + q.y * q.z)
        val cosrCosp = 1f - 2f * (q.x * q.x + q.y * q.y)
        val roll = atan2(sinrCosp, cosrCosp)

        val sinp = 2f * (q.w * q.y - q.z * q.x)
        val pitch = if (kotlin.math.abs(sinp) >= 1f) {
            kotlin.math.PI.toFloat() / 2f * kotlin.math.sign(sinp)
        } else {
            asin(sinp)
        }

        val sinyCosp = 2f * (q.w * q.z + q.x * q.y)
        val cosyCosp = 1f - 2f * (q.y * q.y + q.z * q.z)
        val yaw = atan2(sinyCosp, cosyCosp)

        return Vec3(
            Math.toDegrees(pitch.toDouble()).toFloat(),
            Math.toDegrees(yaw.toDouble()).toFloat(),
            Math.toDegrees(roll.toDouble()).toFloat()
        )
    }

    fun destroy() {
        dynamicBodies.values.forEach { dynamicsWorld.removeRigidBody(it) }
        dynamicBodies.clear()
        vehicleBodies.values.forEach { dynamicsWorld.removeRigidBody(it) }
        vehicleBodies.clear()
        staticColliders.forEach { dynamicsWorld.removeRigidBody(it) }
        staticColliders.clear()
        groundBody?.let { dynamicsWorld.removeRigidBody(it) }
        groundBody = null
    }

    private val vehicleBodies = mutableMapOf<String, RigidBody>()
    private val staticColliders = mutableListOf<RigidBody>()

    fun ensureWorldStaticColliders() {
        if (staticColliders.isNotEmpty()) return
        // Kalu Bhai's Luxury Mansion center & wings + gate pillars
        val boxes = listOf(
            floatArrayOf(-45f, 5f, -55f, 14f, 5f, 8f),
            floatArrayOf(-63f, 3.8f, -53f, 6f, 3.8f, 7f),
            floatArrayOf(-27f, 3.8f, -53f, 6f, 3.8f, 7f)
        )
        boxes.forEach { b ->
            val shape = BoxShape(Vector3f(b[3], b[4], b[5]))
            val tr = Transform().apply {
                setIdentity()
                origin.set(b[0], b[1], b[2])
            }
            val info = RigidBodyConstructionInfo(0f, DefaultMotionState(tr), shape, Vector3f(0f, 0f, 0f))
            val body = RigidBody(info).apply {
                restitution = 0.25f
                friction = 0.7f
            }
            dynamicsWorld.addRigidBody(body)
            staticColliders.add(body)
        }
    }

    fun syncVehicleBodies(vehicles: List<com.example.model.VehicleState>) {
        ensureWorldStaticColliders()
        val ids = vehicles.map { it.id }.toSet()
        val stale = vehicleBodies.keys.filter { it !in ids }
        stale.forEach { id ->
            vehicleBodies.remove(id)?.let { dynamicsWorld.removeRigidBody(it) }
        }
        vehicles.forEach { v ->
            if (!vehicleBodies.containsKey(v.id)) {
                val half = Vector3f(1.02f, 0.65f, 2.20f)
                val shape = BoxShape(half)
                val inertia = Vector3f(0f, 0f, 0f)
                shape.calculateLocalInertia(v.type.massKg, inertia)
                val tr = Transform().apply {
                    setIdentity()
                    origin.set(v.position.x, v.position.y + half.y, v.position.z)
                    setRotation(eulerToQuat(0f, Math.toRadians(v.yawDeg.toDouble()).toFloat(), 0f))
                }
                val body = RigidBody(RigidBodyConstructionInfo(v.type.massKg, DefaultMotionState(tr), shape, inertia)).apply {
                    setDamping(0.28f, 0.85f)
                    restitution = 0.15f
                    friction = 0.75f
                    angularFactor = 0f // Keep chassis upright for crisp GTA handling
                }
                dynamicsWorld.addRigidBody(body)
                vehicleBodies[v.id] = body
            }
        }
    }

    fun applyVehicleControl(
        vehicleId: String,
        yawDeg: Float,
        forwardSpeedMps: Float
    ) {
        val body = vehicleBodies[vehicleId] ?: return
        val rad = Math.toRadians(yawDeg.toDouble())
        val vx = (kotlin.math.sin(rad) * forwardSpeedMps).toFloat()
        val vz = (kotlin.math.cos(rad) * forwardSpeedMps).toFloat()
        val curVel = Vector3f()
        body.getLinearVelocity(curVel)
        body.setLinearVelocity(Vector3f(vx, curVel.y.coerceAtMost(2f), vz))
        val tr = Transform()
        body.getWorldTransform(tr)
        tr.setRotation(eulerToQuat(0f, rad.toFloat(), 0f))
        body.setWorldTransform(tr)
        body.activate(true)
    }

    fun stepVehiclesWorld(dt: Float): Map<String, Vec3> {
        dynamicsWorld.stepSimulation(dt.coerceIn(0.001f, 0.05f), 3)
        val out = mutableMapOf<String, Vec3>()
        val tr = Transform()
        vehicleBodies.forEach { (id, body) ->
            body.getWorldTransform(tr)
            out[id] = Vec3(
                tr.origin.x.coerceIn(-980f, 980f),
                (tr.origin.y - 0.65f).coerceAtLeast(0f),
                tr.origin.z.coerceIn(-980f, 980f)
            )
        }
        return out
    }
}
