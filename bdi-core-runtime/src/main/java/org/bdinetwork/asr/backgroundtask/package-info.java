/// Background Task module (TDR-CORE-0085). The root holds the seam, [BackgroundTasks], which runs a piece of work off
/// the request thread and records each run as a row: who started it, what it is, when it started and finished, and how
/// it ended. A run cut off by a restart is never resumed; it reads as failed for unknown reasons once it is older than
/// [BackgroundTaskConfig#staleAfter]. Wire DTOs live in `dto`, the HTTP boundary in `rest`. Non-null by default
/// (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.backgroundtask;

import org.jspecify.annotations.NullMarked;
