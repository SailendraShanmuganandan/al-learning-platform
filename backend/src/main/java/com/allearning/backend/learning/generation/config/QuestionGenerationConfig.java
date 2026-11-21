package com.allearning.backend.learning.generation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Configuration
@ConfigurationProperties(prefix = "app.generation")
public class QuestionGenerationConfig {

    private int maxQuestionsPerJob = 50;
    private int defaultQuestions = 20;
    private int optionsPerQuestion = 4;
    private int sectionChars = 6000;
    private int maxSections = 12;
    private int existingQuestionsLimit = 200;
    private int jobTimeoutMinutes = 30;
    private List<String> languages = new ArrayList<>(Arrays.asList("EN", "SI", "TA"));
    private boolean schedulerEnabled = true;
    private boolean requireExplanation = true;
    private int explanationMaxChars = 1200;

    public boolean isRequireExplanation() {
        return requireExplanation;
    }

    public void setRequireExplanation(boolean requireExplanation) {
        this.requireExplanation = requireExplanation;
    }

    public int getExplanationMaxChars() {
        return explanationMaxChars;
    }

    public void setExplanationMaxChars(int explanationMaxChars) {
        this.explanationMaxChars = explanationMaxChars;
    }

    public int getMaxQuestionsPerJob() {
        return maxQuestionsPerJob;
    }

    public void setMaxQuestionsPerJob(int maxQuestionsPerJob) {
        this.maxQuestionsPerJob = maxQuestionsPerJob;
    }

    public int getDefaultQuestions() {
        return defaultQuestions;
    }

    public void setDefaultQuestions(int defaultQuestions) {
        this.defaultQuestions = defaultQuestions;
    }

    public int getOptionsPerQuestion() {
        return optionsPerQuestion;
    }

    public void setOptionsPerQuestion(int optionsPerQuestion) {
        if (optionsPerQuestion < 2 || optionsPerQuestion > 6) {
            throw new IllegalArgumentException("Options per question must be between 2 and 6. Configured: " + optionsPerQuestion);
        }
        this.optionsPerQuestion = optionsPerQuestion;
    }

    public int getSectionChars() {
        return sectionChars;
    }

    public void setSectionChars(int sectionChars) {
        this.sectionChars = sectionChars;
    }

    public int getMaxSections() {
        return maxSections;
    }

    public void setMaxSections(int maxSections) {
        this.maxSections = maxSections;
    }

    public int getExistingQuestionsLimit() {
        return existingQuestionsLimit;
    }

    public void setExistingQuestionsLimit(int existingQuestionsLimit) {
        this.existingQuestionsLimit = existingQuestionsLimit;
    }

    public int getJobTimeoutMinutes() {
        return jobTimeoutMinutes;
    }

    public void setJobTimeoutMinutes(int jobTimeoutMinutes) {
        this.jobTimeoutMinutes = jobTimeoutMinutes;
    }

    public List<String> getLanguages() {
        return languages;
    }

    public void setLanguages(List<String> languages) {
        this.languages = languages;
    }

    public boolean isSchedulerEnabled() {
        return schedulerEnabled;
    }

    public void setSchedulerEnabled(boolean schedulerEnabled) {
        this.schedulerEnabled = schedulerEnabled;
    }
}
