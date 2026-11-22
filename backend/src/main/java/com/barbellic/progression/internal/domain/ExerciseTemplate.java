package com.barbellic.progression.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "exercise_templates")
public class ExerciseTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "exercise_key", nullable = false)
    private String exerciseKey;

    @Column(name = "hevy_template_id")
    private String hevyTemplateId;

    @Column(nullable = false)
    private String title;

    protected ExerciseTemplate() {}

    public ExerciseTemplate(UUID userId, String exerciseKey, String hevyTemplateId, String title) {
        this.userId = userId;
        this.exerciseKey = exerciseKey;
        this.hevyTemplateId = hevyTemplateId;
        this.title = title;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getExerciseKey() { return exerciseKey; }
    public String getHevyTemplateId() { return hevyTemplateId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
}
