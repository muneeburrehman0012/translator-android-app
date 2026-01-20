package com.example.myapplication;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.example.myapplication.databinding.FragmentFirstBinding;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FirstFragment extends Fragment {

    private FragmentFirstBinding binding;
    private TextToSpeech textToSpeech;
    private Translator translator;
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private boolean isTranslatorReady = false;
    private String selectedLanguageCode = null;

    private static class Language {
        String code;
        String name;

        Language(String code) {
            this.code = code;
            this.name = new Locale(code).getDisplayName();
        }

        @NonNull
        @Override
        public String toString() {
            return name;
        }
    }

    private final ActivityResultLauncher<Intent> speechRecognizerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    ArrayList<String> results = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (results != null && !results.isEmpty()) {
                        String spokenText = results.get(0);
                        binding.transcribedText.setText(spokenText);
                    }
                }
            });

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, ViewGroup container,
            Bundle savedInstanceState
    ) {
        binding = FragmentFirstBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.startVoiceInput.setOnClickListener(v -> {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now");
            speechRecognizerLauncher.launch(intent);
        });

        binding.clearTextButton.setOnClickListener(v -> {
            binding.transcribedText.setText("");
            binding.translatedText.setText("");
        });

        List<Language> languages = new ArrayList<>();
        for (String languageCode : TranslateLanguage.getAllLanguages()) {
            languages.add(new Language(languageCode));
        }

        ArrayAdapter<Language> adapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, languages);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.languageSelector.setAdapter(adapter);

        binding.languageSelector.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Language targetLanguage = (Language) parent.getItemAtPosition(position);
                selectedLanguageCode = targetLanguage.code;
                isTranslatorReady = false;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                selectedLanguageCode = null;
            }
        });

        textToSpeech = new TextToSpeech(requireContext(), status -> {
            if (status != TextToSpeech.SUCCESS) {
                Toast.makeText(requireContext(), "TextToSpeech initialization failed", Toast.LENGTH_SHORT).show();
            }
        });

        binding.playTranslatedText.setOnClickListener(v -> {
            String text = binding.translatedText.getText().toString();
            if (text.isEmpty()) return;

            if (selectedLanguageCode == null) return;

            Locale selectedLocale = new Locale(selectedLanguageCode);
            int result = textToSpeech.isLanguageAvailable(selectedLocale);

            if (result == TextToSpeech.LANG_MISSING_DATA) {
                Toast.makeText(getContext(), "Voice data for this language is not installed. Starting download...", Toast.LENGTH_LONG).show();
                Intent installIntent = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
                startActivity(installIntent);
                return;
            }
            if (result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Toast.makeText(getContext(), "This language is not supported for speech on your device.", Toast.LENGTH_LONG).show();
                return;
            }

            textToSpeech.setLanguage(selectedLocale);
            textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, null);
        });

        binding.translateButton.setOnClickListener(v -> {
            String text = binding.transcribedText.getText().toString();
            if (text.isEmpty()) {
                Toast.makeText(requireContext(), "No text to translate", Toast.LENGTH_SHORT).show();
                return;
            }
            if (selectedLanguageCode == null) {
                Toast.makeText(requireContext(), "Please select a language", Toast.LENGTH_SHORT).show();
                return;
            }
            updateTranslatorAndTranslate(selectedLanguageCode, text);
        });

        for (int i = 0; i < languages.size(); i++) {
            if (languages.get(i).code.equals(TranslateLanguage.FRENCH)) {
                binding.languageSelector.setSelection(i, false);
                selectedLanguageCode = languages.get(i).code;
                break;
            }
        }
    }

    private void showTranslationLoading(boolean isLoading) {
        if (isLoading) {
            binding.progressBar.setVisibility(View.VISIBLE);
            binding.translatedText.setHint("Translating...");
            binding.translatedText.setText("");
        } else {
            binding.progressBar.setVisibility(View.GONE);
            binding.translatedText.setHint("Translation will appear here");
        }
    }

    private void updateTranslatorAndTranslate(String targetLanguage, String text) {
        showTranslationLoading(true);
        isTranslatorReady = false;
        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(targetLanguage)
                .build();
        translator = Translation.getClient(options);

        DownloadConditions conditions = new DownloadConditions.Builder().build();

        executorService.execute(() -> translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(v -> {
                    if (getActivity() == null) return;
                    getActivity().runOnUiThread(() -> {
                        if (binding == null) return;
                        isTranslatorReady = true;
                        translateText(text);
                    });
                })
                .addOnFailureListener(e -> {
                    if (getActivity() == null) return;
                    getActivity().runOnUiThread(() -> {
                        if (binding == null) return;
                        showTranslationLoading(false);
                        Toast.makeText(getContext(), "Failed to download language model", Toast.LENGTH_SHORT).show();
                    });
                }));
    }

    private void translateText(String text) {
        if (!isTranslatorReady || translator == null) return;
        translator.translate(text)
                .addOnSuccessListener(translatedText -> {
                    if (binding == null) return;
                    showTranslationLoading(false);
                    binding.translatedText.setText(translatedText);
                })
                .addOnFailureListener(e -> {
                    if (binding == null) return;
                    showTranslationLoading(false);
                    Toast.makeText(getContext(), "Translation failed", Toast.LENGTH_SHORT).show();
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }
        if (translator != null) {
            translator.close();
        }
        executorService.shutdown();
        binding = null;
    }
}