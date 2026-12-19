package org.cryptomator.ui.controls;

import javafx.scene.control.TextInputControl;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;

import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.util.Map;

/**
 * Workaround for dead keys being inserted twice by JavaFX on macOS.
 * <p>
 * On macOS a dead key (e.g. <kbd>^</kbd>) is not composed by the keyboard driver but by the input method. JavaFX forwards
 * the dead key itself as regular text input first and the composed result (e.g. {@code ^1}) with the following
 * keystroke. Both end up in the text control, resulting in {@code ^^1} instead of {@code ^1}. See
 * <a href="https://github.com/cryptomator/cryptomator/issues/2168">cryptomator/cryptomator#2168</a> and
 * <a href="https://github.com/openjdk/jfx/issues">openjdk/jfx</a> for the underlying JavaFX bug.
 * <p>
 * This filter holds back a single dead key character until it is clear whether the next text input completes it:
 * <ul>
 *     <li>If the next input starts with the dead key or is its composed character (e.g. {@code ^1} or {@code ê}), the
 *     dead key is dropped and only the completed input is inserted.</li>
 *     <li>Otherwise the dead key was meant literally and is inserted before the next input.</li>
 * </ul>
 * A pending dead key is inserted when any other event (e.g. a shortcut, a mouse click or a focus change) interrupts the
 * input or when the text control is wiped.
 */
final class DeadKeyCompositionFilter {

	/**
	 * Dead key character mapped to the combining mark it composes with the following character.
	 */
	private static final Map<Character, Character> DEAD_KEY_COMBINING_MARKS = Map.ofEntries( //
			Map.entry('^', '\u0302'), // circumflex
			Map.entry('`', '\u0300'), // grave
			Map.entry('~', '\u0303'), // tilde
			Map.entry('\u00B4', '\u0301'), // acute
			Map.entry('\u00A8', '\u0308'), // diaeresis
			Map.entry('\u00AF', '\u0304'), // macron
			Map.entry('\u02D8', '\u0306'), // breve
			Map.entry('\u02C7', '\u030C'), // caron
			Map.entry('\u00B8', '\u0327'), // cedilla
			Map.entry('\u02D9', '\u0307'), // dot above
			Map.entry('\u02DA', '\u030A'), // ring above
			Map.entry('\u02DD', '\u030B'), // double acute
			Map.entry('\u02DB', '\u0328') // ogonek
	);

	private final TextInputControl textInput;
	private String pendingDeadKey;

	DeadKeyCompositionFilter(TextInputControl textInput) {
		this.textInput = textInput;
	}

	void install() {
		textInput.addEventFilter(KeyEvent.KEY_TYPED, this::handleKeyTyped);
		textInput.addEventFilter(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, this::handleInputMethod);
		textInput.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyPressed);
		textInput.addEventFilter(MouseEvent.MOUSE_PRESSED, _ -> flush());
		textInput.focusedProperty().addListener((_, _, focused) -> {
			if (!focused) {
				flush();
			}
		});
		textInput.textProperty().addListener((_, _, _) -> {
			// any text change not caused by this filter makes a pending dead key obsolete
			discard();
		});
	}

	private void handleKeyTyped(KeyEvent event) {
		if (handleText(event.getCharacter())) {
			event.consume();
		}
	}

	private void handleInputMethod(InputMethodEvent event) {
		if (event.getComposed().isEmpty() && handleText(event.getCommitted())) {
			event.consume();
		}
	}

	private void handleKeyPressed(KeyEvent event) {
		boolean shortcut = event.isShortcutDown() || event.isControlDown() || event.isAltDown() || event.isMetaDown();
		boolean printable = !event.getText().isEmpty() && event.getText().codePoints().noneMatch(Character::isISOControl);
		if (shortcut || !printable || event.getCode().isNavigationKey() || event.getCode().isFunctionKey()) {
			flush();
		}
	}

	/**
	 * Processes incoming text input.
	 *
	 * @param text the inserted text
	 * @return {@code true} if the event carrying the text must be consumed because this filter already handled it
	 */
	private boolean handleText(String text) {
		if (text == null || text.isEmpty()) {
			flush();
			return false;
		}
		if (pendingDeadKey != null) {
			if (completesDeadKey(pendingDeadKey, text)) {
				pendingDeadKey = null;
				insert(text);
				return true;
			}
			flush();
		}
		if (isDeadKey(text)) {
			pendingDeadKey = text;
			return true;
		}
		return false;
	}

	private static boolean completesDeadKey(String deadKey, String text) {
		if (text.length() > deadKey.length() && text.startsWith(deadKey)) {
			return true;
		}
		Character combiningMark = DEAD_KEY_COMBINING_MARKS.get(deadKey.charAt(0));
		if (combiningMark != null) {
			int firstCodePoint = text.codePointAt(0);
			String firstChar = text.substring(0, Character.charCount(firstCodePoint));
			return Normalizer.normalize(firstChar, Form.NFD).indexOf(combiningMark) >= 0;
		}
		return false;
	}

	private static boolean isDeadKey(String text) {
		return text.length() == 1 && DEAD_KEY_COMBINING_MARKS.containsKey(text.charAt(0));
	}

	private void insert(String text) {
		textInput.replaceText(textInput.getSelection(), text);
	}

	/**
	 * Inserts a pending dead key, if any.
	 */
	void flush() {
		String deadKey = pendingDeadKey;
		if (deadKey != null) {
			pendingDeadKey = null;
			insert(deadKey);
		}
	}

	/**
	 * Drops a pending dead key, e.g. because the text control is cleared.
	 */
	void discard() {
		pendingDeadKey = null;
	}

}
