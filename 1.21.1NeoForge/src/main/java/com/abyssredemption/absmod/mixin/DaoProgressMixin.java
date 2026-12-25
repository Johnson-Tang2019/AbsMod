package com.abyssredemption.absmod.mixin;

import com.abyssredemption.absmod.garden.DaoProgress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.abyssredemption.daomod.attachment.CultivationData", remap = false)
abstract class DaoProgressMixin implements DaoProgress {}
