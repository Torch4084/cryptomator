package org.cryptomator.common.vaults;

import org.cryptomator.common.Environment;
import org.cryptomator.common.settings.Settings;
import org.cryptomator.common.settings.SettingsProvider;
import org.cryptomator.common.settings.VaultSettings;
import org.cryptomator.common.settings.WhenUnlocked;
import org.cryptomator.cryptofs.VaultConfig;
import org.cryptomator.cryptolib.api.CryptorProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ResourceBundle;

import static org.cryptomator.common.Constants.MASTERKEY_FILENAME;
import static org.cryptomator.common.Constants.VAULTCONFIG_FILENAME;
import static org.cryptomator.cryptofs.common.Constants.DATA_DIR_NAME;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VaultListManagerTest {

	@Test
	void testAssertIsVaultDirectoryWhenDataDirIsMissing(@TempDir Path tmpDir) {
		NotAVaultDirectoryException e = assertThrows(NotAVaultDirectoryException.class, () -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});

		assertEquals(NotAVaultDirectoryException.Reason.MISSING_DATA_DIR, e.notAVaultReason());
	}

	@Test
	void testAssertIsVaultDirectoryWhenDataDirIsFile(@TempDir Path tmpDir) throws IOException {
		Files.createFile(tmpDir.resolve(DATA_DIR_NAME));

		NotAVaultDirectoryException e = assertThrows(NotAVaultDirectoryException.class, () -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});

		assertEquals(NotAVaultDirectoryException.Reason.DATA_NOT_A_DIRECTORY, e.notAVaultReason());
	}

	@Test
	void testAssertIsVaultDirectoryWhenVaultConfigAndMasterkeyAreMissing(@TempDir Path tmpDir) throws IOException {
		Files.createDirectory(tmpDir.resolve(DATA_DIR_NAME));

		NotAVaultDirectoryException e = assertThrows(NotAVaultDirectoryException.class, () -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});

		assertEquals(NotAVaultDirectoryException.Reason.MISSING_VAULT_CONFIG, e.notAVaultReason());
	}

	@Test
	void testAssertIsVaultDirectoryAcceptsModernVault(@TempDir Path tmpDir) throws IOException {
		Files.createDirectory(tmpDir.resolve(DATA_DIR_NAME));
		Files.createFile(tmpDir.resolve(VAULTCONFIG_FILENAME));

		assertDoesNotThrow(() -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});
	}

	@Test
	void testAssertIsVaultDirectoryAcceptsLegacyVaultCandidate(@TempDir Path tmpDir) throws IOException {
		Files.createDirectory(tmpDir.resolve(DATA_DIR_NAME));
		Files.createFile(tmpDir.resolve(MASTERKEY_FILENAME));

		assertDoesNotThrow(() -> {
			VaultListManager.assertIsVaultDirectory(tmpDir);
		});
	}

	@Test
	void testRedetermineVaultStateUpdatesState(@TempDir Path tmpDir) {
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenReturn(tmpDir.resolve("missing"));

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.MISSING, state.getValue());
	}

	@Test
	void testRedetermineVaultStateKeepsUnchangedState(@TempDir Path tmpDir) {
		var state = new VaultState(VaultState.Value.MISSING);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenReturn(tmpDir.resolve("missing"));

		try (var _ = Mockito.mockStatic(Platform.class)) {
			assertEquals(VaultState.Value.MISSING, VaultListManager.redetermineVaultState(vault));
		}

		assertEquals(VaultState.Value.MISSING, state.getValue());
	}

	@Test
	void testRedetermineVaultStateKeepsStateAdmittedMeanwhile(@TempDir Path tmpDir) {
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenAnswer(_ -> {
			state.transition(VaultState.Value.LOCKED, VaultState.Value.PROCESSING); // an unlock is admitted during the check
			return tmpDir.resolve("missing");
		});

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.PROCESSING, state.getValue());
	}

	@Test
	void testRedetermineVaultStateMarksError(@TempDir Path tmpDir) throws IOException {
		var notADirectory = Files.createFile(tmpDir.resolve("file"));
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenReturn(notADirectory);

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.ERROR, state.getValue());
	}

	@Test
	void testRedetermineVaultStateKeepsStateAdmittedMeanwhileOnError(@TempDir Path tmpDir) throws IOException {
		var notADirectory = Files.createFile(tmpDir.resolve("file"));
		var state = new VaultState(VaultState.Value.LOCKED);
		var vault = Mockito.mock(Vault.class);
		Mockito.when(vault.stateProperty()).thenReturn(state);
		Mockito.when(vault.getPath()).thenAnswer(_ -> {
			state.transition(VaultState.Value.LOCKED, VaultState.Value.PROCESSING); // an unlock is admitted during the check
			return notADirectory;
		});

		try (var _ = Mockito.mockStatic(Platform.class)) {
			VaultListManager.redetermineVaultState(vault);
		}

		assertEquals(VaultState.Value.PROCESSING, state.getValue());
	}

	@Test
	void testAddMovedVaultRetainsSettings(@TempDir Path tmpDir) throws IOException {
		var settings = Settings.create(Mockito.mock(SettingsProvider.class), Mockito.mock(Environment.class));
		var vaults = FXCollections.<Vault>observableArrayList();
		var factory = Mockito.mock(VaultComponent.Factory.class);
		answerVaultCreation(factory);

		var oldPath = tmpDir.resolve("old");
		var newPath = tmpDir.resolve("new");
		Files.createDirectories(newPath.resolve(DATA_DIR_NAME));
		var vaultConfigId = writeVaultConfig(newPath);

		var oldSettings = VaultSettings.withRandomId();
		oldSettings.path.set(oldPath);
		oldSettings.vaultConfigId.set(vaultConfigId);
		oldSettings.displayName.set("My Vault");
		oldSettings.actionAfterUnlock.set(WhenUnlocked.REVEAL);
		oldSettings.mountPoint.set(tmpDir.resolve("mount"));
		settings.directories.add(oldSettings);

		var manager = newVaultListManager(vaults, factory, settings);

		try (var _ = Mockito.mockStatic(Platform.class)) {
			Mockito.when(Platform.isFxApplicationThread()).thenReturn(true);

			manager.add(newPath);

			assertEquals(1, vaults.size());
			assertEquals(1, settings.directories.size());
			var retained = settings.directories.getFirst();
			assertEquals(oldSettings.id, retained.id);
			assertEquals(newPath, retained.path.get());
			assertEquals(vaultConfigId, retained.vaultConfigId.get());
			assertEquals("My Vault", retained.displayName.get());
			assertEquals(WhenUnlocked.REVEAL, retained.actionAfterUnlock.get());
			assertEquals(tmpDir.resolve("mount"), retained.mountPoint.get());
			assertEquals(newPath, vaults.getFirst().getPath());
		}
	}

	@Test
	void testAddCopiedVaultDoesNotRetainSettings(@TempDir Path tmpDir) throws IOException {
		var settings = Settings.create(Mockito.mock(SettingsProvider.class), Mockito.mock(Environment.class));
		var vaults = FXCollections.<Vault>observableArrayList();
		var factory = Mockito.mock(VaultComponent.Factory.class);
		answerVaultCreation(factory);

		var oldPath = tmpDir.resolve("old");
		Files.createDirectories(oldPath); // old location still exists, so this is a copy rather than a move
		var newPath = tmpDir.resolve("new");
		Files.createDirectories(newPath.resolve(DATA_DIR_NAME));
		var vaultConfigId = writeVaultConfig(newPath);

		var oldSettings = VaultSettings.withRandomId();
		oldSettings.path.set(oldPath);
		oldSettings.vaultConfigId.set(vaultConfigId);
		settings.directories.add(oldSettings);

		var manager = newVaultListManager(vaults, factory, settings);

		try (var _ = Mockito.mockStatic(Platform.class)) {
			Mockito.when(Platform.isFxApplicationThread()).thenReturn(true);

			var added = manager.add(newPath);

			assertEquals(2, vaults.size());
			assertEquals(2, settings.directories.size());
			assertNotEquals(oldSettings.id, added.getVaultSettings().id);
			assertEquals(vaultConfigId, added.getVaultSettings().vaultConfigId.get());
		}
	}

	@Test
	void testVaultConfigIdIsDeterminedForExistingVault(@TempDir Path tmpDir) throws IOException {
		var settings = Settings.create(Mockito.mock(SettingsProvider.class), Mockito.mock(Environment.class));
		var vaults = FXCollections.<Vault>observableArrayList();
		var factory = Mockito.mock(VaultComponent.Factory.class);
		answerVaultCreation(factory);

		var vaultPath = tmpDir.resolve("vault");
		Files.createDirectories(vaultPath.resolve(DATA_DIR_NAME));
		var vaultConfigId = writeVaultConfig(vaultPath);

		var vaultSettings = VaultSettings.withRandomId();
		vaultSettings.path.set(vaultPath);
		settings.directories.add(vaultSettings);

		newVaultListManager(vaults, factory, settings);

		assertEquals(vaultConfigId, vaultSettings.vaultConfigId.get());
	}

	private static VaultListManager newVaultListManager(ObservableList<Vault> vaults, VaultComponent.Factory factory, Settings settings) {
		var resourceBundle = Mockito.mock(ResourceBundle.class);
		Mockito.when(resourceBundle.getString("defaults.vault.vaultName")).thenReturn("Vault");
		return new VaultListManager(vaults, Mockito.mock(AutoLocker.class), List.of(), factory, resourceBundle, settings);
	}

	private static void answerVaultCreation(VaultComponent.Factory factory) {
		Mockito.when(factory.create(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any())).thenAnswer(invocation -> {
			VaultSettings vaultSettings = invocation.getArgument(0);
			VaultConfigCache configCache = invocation.getArgument(1);
			VaultState.Value state = invocation.getArgument(2);

			var vaultState = new VaultState(state);
			var vault = Mockito.mock(Vault.class);
			Mockito.when(vault.getVaultSettings()).thenReturn(vaultSettings);
			Mockito.when(vault.getId()).thenReturn(vaultSettings.id);
			Mockito.when(vault.getPath()).thenAnswer(_ -> vaultSettings.path.get());
			Mockito.when(vault.stateProperty()).thenReturn(vaultState);
			Mockito.when(vault.getVaultConfigCache()).thenReturn(configCache);
			Mockito.when(vault.isUnlocked()).thenReturn(state == VaultState.Value.UNLOCKED);
			Mockito.when(vault.isProcessing()).thenReturn(state == VaultState.Value.PROCESSING);

			var component = Mockito.mock(VaultComponent.class);
			Mockito.when(component.vault()).thenReturn(vault);
			return component;
		});
	}

	private static String writeVaultConfig(Path vaultPath) throws IOException {
		var config = VaultConfig.createNew() //
				.cipherCombo(CryptorProvider.Scheme.SIV_GCM) //
				.shorteningThreshold(42) //
				.build();
		Files.writeString(vaultPath.resolve(VAULTCONFIG_FILENAME), config.toToken("test", new byte[64]));
		return config.getId();
	}

}
