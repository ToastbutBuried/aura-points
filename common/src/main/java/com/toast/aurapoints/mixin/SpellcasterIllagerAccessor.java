package com.toast.aurapoints.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The Mender raises its arms while it heals (arena/WaveMobs): the spell type itself is protected, the synced byte is enough. */
@Mixin(SpellcasterIllager.class)
public interface SpellcasterIllagerAccessor {
	@Accessor("DATA_SPELL_CASTING_ID")
	static EntityDataAccessor<Byte> aurapoints$spell() {
		throw new AssertionError();
	}
}
