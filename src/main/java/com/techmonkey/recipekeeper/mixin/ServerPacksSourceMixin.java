package com.techmonkey.recipekeeper.mixin;

import com.techmonkey.recipekeeper.EditsPack;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.validation.DirectoryValidator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds config/recipe-keeper as a data pack folder to every world's data pack list. */
@Mixin(ServerPacksSource.class)
public abstract class ServerPacksSourceMixin {
    @Inject(
            method = "createPackRepository(Ljava/nio/file/Path;Lnet/minecraft/world/level/validation/DirectoryValidator;)Lnet/minecraft/server/packs/repository/PackRepository;",
            at = @At("RETURN"))
    private static void recipeKeeper$addEditsFolder(Path datapackFolder, DirectoryValidator validator, CallbackInfoReturnable<PackRepository> cir) {
        PackRepositoryAccessor repository = (PackRepositoryAccessor) cir.getReturnValue();
        Set<RepositorySource> sources = new LinkedHashSet<>(repository.recipeKeeper$getSources());
        sources.add(EditsPack.createSource(validator));
        repository.recipeKeeper$setSources(sources);
    }
}
