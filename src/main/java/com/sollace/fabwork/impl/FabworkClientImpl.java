package com.sollace.fabwork.impl;

import com.sollace.fabwork.api.client.ModProvisionCallback;

import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.common.collect.Streams;
import com.sollace.fabwork.api.client.FabworkClient;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.DisconnectionDetails;

public class FabworkClientImpl implements ClientModInitializer {
    private static final Logger LOGGER = LogManager.getLogger("Fabwork::CLIENT");
    private static final SynchronisationState EMPTY_STATE = new SynchronisationState(FabworkImpl.INSTANCE.getInstalledMods(), Stream.empty());

    private static SynchronisationState STATE = EMPTY_STATE;
    public static final FabworkClient INSTANCE = () -> STATE.installedOnServer().stream();

    @Override
    public void onInitializeClient() {
        if (Debug.NO_CLIENT) {
            return;
        }

        if (!FabworkConfig.INSTANCE.get().disableLoginProtocol) {
            ClientConfigurationConnectionEvents.INIT.register((_, _) -> {
                LoaderUtil.invokeUntrusted(() -> {
                    STATE.installedOnServer().forEach(entry -> {
                        ModProvisionCallback.EVENT.invoker().onModProvisioned(entry, false);
                    });
                    STATE = EMPTY_STATE;
                }, "Client connection init");
            });
            ClientConfigurationNetworking.registerGlobalReceiver(ConsentMessage.ID, (payload, context) -> {
                LoaderUtil.invokeUntrusted(() -> {
                    final FabworkConfig config = FabworkConfig.INSTANCE.get();

                    STATE = new SynchronisationState(Streams.concat(FabworkImpl.INSTANCE.getInstalledMods(), config.getCustomRequiredMods()), payload.entries().right().orElseThrow().stream());
                    LOGGER.info("Got mod list from server: {}", ModEntriesUtil.stringify(STATE.installedOnServer()));
                    STATE.verify(LOGGER, true).ifPresentOrElse(disconnectReason -> {
                        context.packetListener().onDisconnect(new DisconnectionDetails(disconnectReason));
                    }, () -> {
                        context.responseSender().sendPacket(new ConsentMessage(
                                ServerSynchronisationState.computeModsHash(STATE.installedOnClient().stream().filter(entry -> entry.requirement().isRequiredOnClient()))
                        ));
                    });
                }, "Responding to server sync packet");
            });

            ClientConfigurationConnectionEvents.COMPLETE.register((handler, _) -> {
                LoaderUtil.invokeUntrusted(() -> {
                    STATE.verify(LOGGER, true).ifPresent(disconnectReason -> {
                       handler.onDisconnect(new DisconnectionDetails(disconnectReason));
                    });
                }, "Entering play state");
            });
        }
        LoaderUtil.invokeEntryPoints("fabwork:client", ClientModInitializer.class, ClientModInitializer::onInitializeClient);

        LOGGER.info("Loaded Fabwork {}", FabricLoader.getInstance().getModContainer("fabwork").get().getMetadata().getVersion().getFriendlyString());
    }
}
