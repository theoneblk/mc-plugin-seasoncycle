package dev.example.seasoncycle.storage;

import dev.example.seasoncycle.TestConfig;
import dev.example.seasoncycle.config.PluginSettings;
import dev.example.seasoncycle.domain.Season;
import dev.example.seasoncycle.domain.WorldCalendar;
import dev.example.seasoncycle.service.SeasonState;
import dev.example.worldcore.api.SaveQueue;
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
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Logger;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
        List<Runnable> pending = new ArrayList<>();
        StateStore store = open(state, pending::add);
        state.calendars().register(new WorldCalendar(world, "world", 1, 1, Season.SPRING));
        store.autosave();
        state.calendars().advanceDay(world);
        store.saveAndClose();
        pending.forEach(Runnable::run);

        SeasonState restarted = new SeasonState(settings);
        open(restarted, Runnable::run).saveAndClose();
        assertEquals(2, restarted.calendars().get(world).orElseThrow().totalDaysElapsed());
    }

    @Test
    void aBackupHoldsTheStateFromWhenItWasAskedFor() throws Exception {
        PluginSettings settings = TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings();
        UUID world = UUID.randomUUID();
        SeasonState state = new SeasonState(settings);
        StateStore store = open(state, Runnable::run);
        state.calendars().register(new WorldCalendar(world, "world", 1, 1, Season.SPRING));
        Path backup = folder.resolve("backup.zip");
        store.backUpTo(backup).get();
        store.saveAndClose();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(backup))) {
            assertEquals("seasoncycle.mv.db", zip.getNextEntry().getName());
        }
        ExecutionException late = assertThrows(ExecutionException.class,
                () -> store.backUpTo(folder.resolve("late.zip")).get());
        assertInstanceOf(RejectedExecutionException.class, late.getCause());
    }

    @Test
    void anAutosaveDuringAnotherOneIsLeftToTheNext() throws Exception {
        PluginSettings settings = TestConfig.load(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"))).settings();
        SeasonState state = new SeasonState(settings);
        List<Runnable> pending = new ArrayList<>();
        StateStore store = open(state, pending::add);
        store.autosave();
        store.autosave();
        assertEquals(1, pending.size());
        pending.removeFirst().run();
        store.autosave();
        assertEquals(1, pending.size());
        store.saveAndClose();
    }

    private StateStore open(SeasonState state, Executor async) throws StorageException {
        Logger logger = Logger.getLogger("test");
        return StateStore.open(folder.resolve("seasoncycle"), state, new SaveQueue(async, logger),
                Runnable::run, logger);
    }
}
