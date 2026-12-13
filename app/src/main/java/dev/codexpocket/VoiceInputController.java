package dev.codexpocket;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.widget.EditText;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.Arrays;
import android.content.Intent;

import static dev.codexpocket.IosStyle.BLUE;

final class VoiceInputController {
    interface Listener {
        void notice(String message);
    }

    static final int MICROPHONE_PERMISSION = 17;
    private final Activity activity;
    private final SharedPreferences preferences;
    private final Listener listener;
    private SpeechRecognizer recognizer;
    private EditText pendingEditor;
    private ImageView pendingMicrophone;
    private EditText editor;
    private ImageView microphone;
    private int start;
    private int end;
    private CharSequence originalHint;

    VoiceInputController(Activity activity, SharedPreferences preferences, Listener listener) {
        this.activity = activity;
        this.preferences = preferences;
        this.listener = listener;
    }

    boolean isActiveFor(EditText target) {
        return recognizer != null && editor == target;
    }

    void toggle(EditText target, ImageView button) {
        if (recognizer != null) {
            if (editor == target) {
                recognizer.stopListening();
                return;
            }
            finish(true);
        }
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            listener.notice("Voice input is unavailable on this device.");
            return;
        }
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            pendingEditor = target;
            pendingMicrophone = button;
            activity.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, MICROPHONE_PERMISSION);
            return;
        }
        start(target, button);
    }

    boolean onPermissionResult(int[] grants) {
        if (pendingEditor == null || pendingMicrophone == null) return false;
        EditText target = pendingEditor;
        ImageView button = pendingMicrophone;
        pendingEditor = null;
        pendingMicrophone = null;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) start(target, button);
        else listener.notice("Allow microphone access to dictate messages.");
        return true;
    }

    void chooseLanguage() {
        String current = preferences.getString("dictation_language", "uk-UA");
        String[] labels = {"Українська", "English", "System language"};
        String[] values = {"uk-UA", "en-US", ""};
        int selected = Arrays.asList(values).indexOf(current);
        new AlertDialog.Builder(activity)
            .setTitle("Voice input language")
            .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                preferences.edit().putString("dictation_language", values[which]).apply();
                dialog.dismiss();
                listener.notice("Voice input: " + labels[which]);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void finish(boolean cancel) {
        SpeechRecognizer active = recognizer;
        recognizer = null;
        if (active != null) {
            if (cancel) active.cancel();
            active.destroy();
        }
        if (microphone != null) {
            microphone.setImageTintList(ColorStateList.valueOf(BLUE));
            microphone.setContentDescription("Voice input");
        }
        if (editor != null) editor.setHint(originalHint);
        editor = null;
        microphone = null;
        originalHint = null;
    }

    private void start(EditText target, ImageView button) {
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            listener.notice("Voice input is unavailable on this device.");
            return;
        }
        editor = target;
        microphone = button;
        originalHint = target.getHint();
        start = Math.max(0, target.getSelectionStart());
        end = Math.max(start, target.getSelectionEnd());
        target.setHint("Listening…");
        button.setImageTintList(ColorStateList.valueOf(0xffff6b68));
        button.setContentDescription("Stop voice input");
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(activity);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (editor == target) target.setHint("Listening…");
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onEvent(int eventType, Bundle params) {}
                @Override public void onPartialResults(Bundle results) { apply(results); }
                @Override public void onResults(Bundle results) {
                    apply(results);
                    finish(false);
                }
                @Override public void onError(int error) {
                    finish(false);
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        listener.notice("No speech detected. Tap the mic and try again.");
                    } else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        listener.notice("Allow microphone access to dictate messages.");
                    } else if (error == SpeechRecognizer.ERROR_NETWORK
                        || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                        || error == SpeechRecognizer.ERROR_SERVER
                        || error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED) {
                        listener.notice("Speech recognition is unavailable. Check your connection.");
                    } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                        listener.notice("Voice input failed (" + error + ").");
                    }
                }
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            String language = preferences.getString("dictation_language", "uk-UA");
            if (!language.isEmpty()) {
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language);
            }
            recognizer.startListening(intent);
        } catch (RuntimeException error) {
            finish(true);
            listener.notice("Could not start voice input.");
        }
    }

    private void apply(Bundle result) {
        if (result == null || editor == null) return;
        ArrayList<String> phrases = result.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (phrases == null || phrases.isEmpty()) return;
        String recognized = phrases.get(0).trim();
        Editable text = editor.getText();
        int from = Math.min(start, text.length());
        int to = Math.min(Math.max(from, end), text.length());
        text.replace(from, to, recognized);
        end = from + recognized.length();
        editor.setSelection(end);
    }
}
