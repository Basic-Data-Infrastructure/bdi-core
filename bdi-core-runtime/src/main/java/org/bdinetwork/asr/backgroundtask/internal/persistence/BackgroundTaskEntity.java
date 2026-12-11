package org.bdinetwork.asr.backgroundtask.internal.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.bdinetwork.asr.backgroundtask.TaskKind;
import org.bdinetwork.asr.backgroundtask.TaskState;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// One Background Task run. Written when the task is accepted, [TaskState#RUNNING] with no finish; again when a worker
/// begins it, moving [#startedAt] to that moment; and once more when the work ends, with its finish time and outcome.
///
/// @apiNote [#state] only ever holds [TaskState#RUNNING], [TaskState#SUCCEEDED] or
///          [TaskState#FAILED]; [TaskState#FAILED_UNKNOWN] is a reading of an old unfinished row and is never stored.
@Entity
@Table(name = "background_task")
public class BackgroundTaskEntity {

    @Id
    @GeneratedValue
    @Column(name = "background_task_id")
    public UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    public TaskKind kind;

    @Column(name = "label", nullable = false)
    public String label;

    @Column(name = "total", nullable = false)
    public int total;

    @Column(name = "owner_sub", nullable = false)
    public UUID ownerSub;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false)
    public TaskState state;

    @Column(name = "outcome_key")
    public @Nullable String outcomeKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "outcome_params")
    public @Nullable JsonNode outcomeParams;

    @Column(name = "started_at", nullable = false)
    public Instant startedAt;

    @Column(name = "finished_at")
    public @Nullable Instant finishedAt;
}
