package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.config.PluginSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.worldcore.api.StorageException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.logging.Logger;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StateStoreTest {

    @TempDir
    Path folder;

    @Test
    void aLateAutosaveNeverOverwritesTheFinalSave() throws Exception {
        PluginSettings settings = TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings();
        UUID world = UUID.randomUUID();
        SeasonState state = new SeasonState(settings);
        StateStore store = open(state);
        state.calendars().register(new WorldCalendar(world, "world", 1, 1, Season.SPRING));
        List<Runnable> pending = new ArrayList<>();
        store.autosave(pending::add);
        state.calendars().advanceDay(world);
        store.saveAndClose();
        pending.forEach(Runnable::run);

        SeasonState restarted = new SeasonState(settings);
        open(restarted).saveAndClose();
        assertEquals(2, restarted.calendars().get(world).orElseThrow().totalDaysElapsed());
    }

    @Test
    void aBackupHoldsTheStateFromWhenItWasAskedFor() throws Exception {
        PluginSettings settings = TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings();
        UUID world = UUID.randomUUID();
        SeasonState state = new SeasonState(settings);
        StateStore store = open(state);
        state.calendars().register(new WorldCalendar(world, "world", 1, 1, Season.SPRING));
        Path backup = folder.resolve("backup.zip");
        store.backUpTo(backup, Runnable::run).get();
        store.saveAndClose();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(backup))) {
            assertEquals("seasoncycle.mv.db", zip.getNextEntry().getName());
        }
        assertThrows(ExecutionException.class,
                () -> store.backUpTo(folder.resolve("late.zip"), Runnable::run).get());
    }

    private StateStore open(SeasonState state) throws StorageException {
        return StateStore.open(folder, state, Logger.getLogger("test"));
    }
}
