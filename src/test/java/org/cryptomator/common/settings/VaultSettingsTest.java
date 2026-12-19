/*******************************************************************************
 * Copyright (c) 2016, 2017 Sebastian Stenzel and others.
 * All rights reserved.
 * This program and the accompanying materials are made available under the terms of the accompanying LICENSE file.
 *
 * Contributors:
 *     Sebastian Stenzel - initial API and implementation
 *******************************************************************************/
package org.cryptomator.common.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

public class VaultSettingsTest {

	@ParameterizedTest(name = "VaultSettings.normalizeDisplayName({0}) = {1}")
	@CsvSource(value = {
			"a\u000Fa,a_a",
			": \\,_ _",
			"汉语,汉语",
			"..,_",
			"a\ta,a\u0020a",
			"'\t\n\r',_"
	})
	public void testNormalize(String test, String expected) {
		assertEquals(expected, VaultSettings.normalizeDisplayName(test));
	}

	@Test
	public void testCopyForPathRetainsSettings() {
		var json = new VaultSettingsJson();
		json.id = "id";
		json.path = "old";
		json.vaultConfigId = "config-id";
		json.displayName = "My Vault";
		json.actionAfterUnlock = WhenUnlocked.REVEAL;
		var settings = new VaultSettings(json);

		var copy = settings.copyForPath(Path.of("new"));

		assertNotSame(settings, copy);
		assertEquals(settings, copy);
		assertEquals("id", copy.id);
		assertEquals(Path.of("new"), copy.path.get());
		assertEquals("config-id", copy.vaultConfigId.get());
		assertEquals("My Vault", copy.displayName.get());
		assertEquals(WhenUnlocked.REVEAL, copy.actionAfterUnlock.get());
	}

}
