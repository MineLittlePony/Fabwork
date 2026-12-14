package com.sollace.fabwork.impl;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.logging.log4j.Logger;

import com.google.common.hash.Hashing;
import com.sollace.fabwork.api.ModEntry;
import com.sollace.fabwork.api.client.ModProvisionCallback;

import net.minecraft.network.chat.Component;

record ServerSynchronisationState(
        String requiredOnClient,
        List<ModEntryImpl> installedOnServer) {

    public ServerSynchronisationState(String requiredOnClient, Stream<ModEntryImpl> installedOnServer) {
        this(requiredOnClient, installedOnServer.toList());
    }

    public static String computeModsHash(Stream<? extends ModEntry> entries) {
        return Hashing.sha256().hashUnencodedChars(entries.map(ModEntry::modId).sorted().collect(Collectors.joining())).toString();
    }

    public Optional<Component> verify(Logger logger) {

        List<ModEntryImpl> installedRequired = installedOnServer.stream().filter(c -> c.requirement().isRequiredOnClient()).toList();
        String serverModsHash = computeModsHash(installedRequired.stream());

        if (!requiredOnClient.contentEquals(serverModsHash)) {
            installedOnServer.stream().forEach(entry -> {
                ModProvisionCallback.EVENT.invoker().onModProvisioned(entry, false);
            });
            Component errorMessage = createErrorMessage(installedRequired);
            logger.error(errorMessage.getString());

            if (FabworkConfig.INSTANCE.get().doNotEnforceModMatching) {
                logger.info("Connection would fail with message '{}' but was allowed anyway due to configured rules.", errorMessage.toString());
                return Optional.empty();
            }

            return Optional.of(errorMessage);
        }

        installedOnServer.stream().forEach(entry -> {
            ModProvisionCallback.EVENT.invoker().onModProvisioned(entry, true);
        });

        String[] installed = installedOnServer.stream().map(ModEntry::modId).toArray(String[]::new);

        logger.info("Connection succeeded with {} syncronised mod(s) [{}]", installed.length, String.join(", ", installed));
        return Optional.empty();
    }

    private Component createErrorMessage(List<? extends ModEntry> required) {
        return Component.translatable("Client is missing one or more required mods: [%s]", ModEntriesUtil.stringify(required));
    }
}