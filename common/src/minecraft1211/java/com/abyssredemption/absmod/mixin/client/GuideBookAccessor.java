package com.abyssredemption.absmod.mixin.client;

import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read the book actually open on screen, independent of player inventory changes. */
@Mixin(BookViewScreen.class)
public interface GuideBookAccessor {
    @Accessor("bookAccess")
    BookViewScreen.BookAccess absmod$getBook();

    @Accessor("currentPage")
    int absmod$getPage();
}
