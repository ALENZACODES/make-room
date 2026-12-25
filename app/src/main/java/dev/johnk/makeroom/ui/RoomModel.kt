package dev.johnk.makeroom.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import dev.johnk.makeroom.core.Box3
import dev.johnk.makeroom.core.BoxKind

private fun colour(kind: BoxKind): Color4 =
    when (kind) {
        BoxKind.FLOOR -> Color4(0.93f, 0.94f, 0.97f, 1f)
        BoxKind.TABLE -> Color4(0.85f, 0.78f, 0.64f, 1f)
        BoxKind.FURNITURE -> Color4(0.72f, 0.64f, 0.50f, 1f)
        BoxKind.CHAIR -> Color4(0.55f, 0.61f, 0.72f, 1f)
        BoxKind.CHAIR_BACK -> Color4(0.45f, 0.51f, 0.64f, 1f)
        BoxKind.GUEST_SEAT -> Color4(0.004f, 0.122f, 0.357f, 1f)
        BoxKind.KEPT_TUCKED -> Color4(0.18f, 0.49f, 0.20f, 1f)
        BoxKind.ROUTE -> Color4(0.004f, 0.122f, 0.357f, 1f)
        BoxKind.BLOCKED_ROUTE -> Color4(0.60f, 0f, 0f, 1f)
        BoxKind.PINCH -> Color4(0.85f, 0.1f, 0.1f, 1f)
    }

private fun isChairPart(b: Box3) = b.kind in setOf(BoxKind.CHAIR, BoxKind.CHAIR_BACK, BoxKind.GUEST_SEAT, BoxKind.KEPT_TUCKED)

/**
 * Keeps one box entity per [Box3.id] inside a 3D view. New boxes are created, known boxes move to
 * their new place, and boxes that are gone are removed.
 */
class ModelHolder(private val lifeSize: Boolean) {
    private val entities = HashMap<String, Entity>()
    private val materials = HashMap<BoxKind, UnlitMaterial>()
    private val unitBox: MeshResource = MeshResource.createBox(Vector3(1f, 1f, 1f), 0f)
    var root: Entity? = null
    private val chairOf = HashMap<Entity, String>()

    fun chairFor(e: Entity?): String? = if (e == null) null else chairOf[e]

    private fun material(kind: BoxKind): UnlitMaterial = materials.getOrPut(kind) {
        UnlitMaterial.create(BlendingMode.OPAQUE).also { it.setBaseColor(colour(kind)) }
    }

    fun sync(content: com.pico.spatial.core.container.SpatialViewContent, boxes: List<Box3>) {
        val parent = root ?: Entity().also {
            root = it
            content.addEntity(it)
        }
        val ids = boxes.map { it.id }.toSet()
        val gone = entities.keys.filter { it !in ids }
        for (id in gone) {
            entities.remove(id)?.let {
                chairOf.remove(it)
                parent.removeChild(it)
                it.destroy()
            }
        }
        for (b in boxes) {
            val e = entities[b.id]
            if (e == null) {
                val m = ModelEntity(unitBox, material(b.kind))
                if (isChairPart(b)) chairOf[m] = b.id.substringBefore("-")
                place(m, b)
                if (isChairPart(b)) {
                    m.components.set(InteractableComponent())
                }
                parent.addChild(m)
                entities[b.id] = m
            } else {
                place(e, b)
            }
        }
    }

    private fun place(e: Entity, b: Box3) {
        val t = e.components.get(TransformComponent::class.java) ?: TransformComponent().also { e.components.set(it) }
        t.position = Vector3(b.cx.toFloat(), b.cy.toFloat(), b.cz.toFloat())
        t.scaleVector = Vector3(b.sx.toFloat(), b.sy.toFloat(), b.sz.toFloat())
        t.eulerAngles = EulerAngles(0f, b.rotationDeg.toFloat(), 0f)
    }
}

private typealias ModelComponent = com.pico.spatial.core.ecs.ModelComponent

/**
 * 3D view of the dining room built from boxes. At 1:10 it is a tabletop model; at 1:1 the doorway
 * is at the origin. Pinching a chair picks that seat.
 */
@Composable
fun RoomModelView(
    boxes: List<Box3>,
    lifeSize: Boolean,
    onSeatTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val holder = remember(lifeSize) { ModelHolder(lifeSize) }
    val context = LocalContext.current
    SpatialView(
        modifier = modifier.pointerInput(Unit) {
            detectSpatialTapGesture(context, TargetEntity.any()) { tap ->
                holder.chairFor(tap.targetEntity)?.let(onSeatTap)
            }
        },
        initial = { content, _ ->
            holder.sync(content, boxes)
            holder.root?.let { root ->
                val t = root.components.get(TransformComponent::class.java) ?: TransformComponent().also { root.components.set(it) }
                if (lifeSize) {
                    // Life size: the doorway sits in front of the viewer, the room runs away from them.
                    t.position = Vector3(0f, -1.2f, -1.0f)
                } else {
                    // Tabletop: tilt the model so the tops of the table and chairs are seen.
                    t.position = Vector3(0f, -0.05f, -0.55f)
                    t.eulerAngles = EulerAngles(-50f, 0f, 0f)
                }
            }
        },
        update = { content, _ -> holder.sync(content, boxes) },
    )
}
