package dev.kitsuya.rpc.mixin;

import dev.kitsuya.rpc.Client;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
abstract class ConnectMixin {
    @Inject(method = "connect", at = @At("HEAD"))
    private void rememberHost(Minecraft mc, ServerAddress address, ServerData entry,
                              TransferState transfer, CallbackInfo ci) {
        Client.connectingTo(address.getHost());
    }
}

