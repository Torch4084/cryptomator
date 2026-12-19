package org.cryptomator.ui.controls;

import org.cryptomator.JavaFXUtil;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import javafx.event.Event;
import javafx.scene.control.TextField;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import java.util.List;

public class DeadKeyCompositionFilterTest {

	@BeforeAll
	public static void initJavaFx() throws InterruptedException {
		var isRunning = JavaFXUtil.startPlatform();
		Assumptions.assumeTrue(isRunning);
	}

	/**
	 * Installs the filter and a handler mimicking the default text insertion of a text field, which isn't available without a skin.
	 */
	private static TextField createTextFieldWithFilter() {
		TextField textField = new TextField();
		new DeadKeyCompositionFilter(textField).install();
		textField.addEventHandler(KeyEvent.KEY_TYPED, event -> {
			if (!event.isConsumed()) {
				textField.replaceText(textField.getSelection(), event.getCharacter());
			}
		});
		textField.addEventHandler(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, event -> {
			if (!event.isConsumed()) {
				textField.replaceText(textField.getSelection(), event.getCommitted());
			}
		});
		return textField;
	}

	private static void type(TextField textField, String character) {
		Event.fireEvent(textField, new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED, false, false, false, false));
	}

	private static void commitInputMethod(TextField textField, String committed) {
		Event.fireEvent(textField, new InputMethodEvent(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, List.of(), committed, committed.length()));
	}

	private static void press(TextField textField, KeyCode code, String text) {
		Event.fireEvent(textField, new KeyEvent(KeyEvent.KEY_PRESSED, "", text, code, false, false, false, false));
	}

	@Nested
	@DisplayName("Completing a dead key")
	public class Completion {

		@Test
		@DisplayName("^ followed by ^1 yields ^1")
		public void circumflexFollowedByComposedKeyTyped() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			type(textField, "^1");

			Assertions.assertEquals("^1", textField.getText());
		}

		@Test
		@DisplayName("^ followed by ^1 committed by the input method yields ^1")
		public void circumflexFollowedByComposedInputMethodCommit() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			commitInputMethod(textField, "^1");

			Assertions.assertEquals("^1", textField.getText());
		}

		@Test
		@DisplayName("^ followed by ê yields ê")
		public void circumflexFollowedByComposedVowel() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			type(textField, "ê");

			Assertions.assertEquals("ê", textField.getText());
		}

		@Test
		@DisplayName("^ followed by é yields ^é")
		public void circumflexFollowedByOtherComposedVowel() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			type(textField, "é");

			Assertions.assertEquals("^é", textField.getText());
		}

		@Test
		@DisplayName("^ followed by q yields ^q")
		public void circumflexFollowedByNonComposableChar() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			type(textField, "q");

			Assertions.assertEquals("^q", textField.getText());
		}

		@Test
		@DisplayName("^ followed by ^ followed by 1 yields ^^1")
		public void consecutiveDeadKeys() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			type(textField, "^");
			type(textField, "1");

			Assertions.assertEquals("^^1", textField.getText());
		}
	}

	@Nested
	@DisplayName("Interrupting a dead key")
	public class Interruption {

		@Test
		@DisplayName("a dead key is inserted before a shortcut")
		public void flushOnShortcut() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			Event.fireEvent(textField, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.V, false, true, false, false));

			Assertions.assertEquals("^", textField.getText());
		}

		@Test
		@DisplayName("a dead key is inserted before a navigation key")
		public void flushOnNavigation() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "^");
			press(textField, KeyCode.ENTER, "\r");

			Assertions.assertEquals("^", textField.getText());
		}

		@Test
		@DisplayName("a dead key is discarded when the field is wiped")
		public void discardOnWipe() {
			SecurePasswordField passwordField = new SecurePasswordField();
			passwordField.addEventHandler(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, event -> {
				if (!event.isConsumed()) {
					passwordField.replaceText(passwordField.getSelection(), event.getCommitted());
				}
			});

			Event.fireEvent(passwordField, new KeyEvent(KeyEvent.KEY_TYPED, "^", "", KeyCode.UNDEFINED, false, false, false, false));
			passwordField.wipe();
			Event.fireEvent(passwordField, new InputMethodEvent(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, List.of(), "1", 1));

			Assertions.assertEquals("1", passwordField.getCharacters().toString());
		}
	}

	@Nested
	@DisplayName("Regular input")
	public class RegularInput {

		@Test
		@DisplayName("a regular character is inserted immediately")
		public void regularChar() {
			TextField textField = createTextFieldWithFilter();

			type(textField, "a");

			Assertions.assertEquals("a", textField.getText());
		}

		@Test
		@DisplayName("a regular multi-char input is inserted immediately")
		public void regularMultiChar() {
			TextField textField = createTextFieldWithFilter();

			commitInputMethod(textField, "abc");

			Assertions.assertEquals("abc", textField.getText());
		}
	}

}
