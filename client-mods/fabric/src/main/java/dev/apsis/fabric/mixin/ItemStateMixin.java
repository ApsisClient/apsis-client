//#file MC>=12102
package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ItemPhysicsHooks;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Item Physics: whether the item rests on the ground, and its id (for a stable angle). */
@Mixin(ItemEntityRenderState.class)
abstract class ItemStateMixin implements ItemPhysicsHooks.State {
    @Unique private boolean apsis$ground;
    @Unique private int apsis$id;
    public boolean apsis$onGround() { return apsis$ground; }
    public int apsis$id() { return apsis$id; }
    public void apsis$set(boolean ground, int id) { apsis$ground = ground; apsis$id = id; }
}
