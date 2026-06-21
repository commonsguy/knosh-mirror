package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AgentStatus

private const val ESC_CODE = 27

private val SPINNER_FRAMES = listOf("⣾", "⣽", "⣻", "⢿", "⡿", "⣟", "⣯", "⣷")

private val CLEAR_TO_END_OF_LINE = "${Char(ESC_CODE)}[K"

/**
 * Returns the human-readable label shown on the status line for this [AgentStatus]. The label carries no spinner frame.
 *
 * @return the label text
 * @receiver the status to describe
 */
internal fun AgentStatus.label(): String =
  when (this) {
    AgentStatus.Starting -> "starting…"
    AgentStatus.CallingModel -> "calling model…"
    is AgentStatus.RunningTool -> "running tool: $toolName"
  }

/**
 * A single-line, in-place terminal status indicator rendered to stderr.
 *
 * Each call to [update] advances an 8-frame Braille spinner by one position (cycling back to the start after the eighth
 * frame) and rewrites the line as a carriage return, the frame, the label, then a clear-to-end-of-line sequence, with
 * no trailing newline, so successive updates overwrite one another. [clear] erases the line. The spinner advances
 * independently of the label: the frame is purely a function of how many updates have occurred.
 *
 * Rendering is dependency-free raw ANSI; callers must construct a [StatusLine] only when stderr is an interactive
 * terminal.
 *
 * @param write the sink that receives raw output fragments; defaults to writing to and flushing `System.err`
 */
internal class StatusLine(
  private val write: (String) -> Unit = { fragment ->
    System.err.print(fragment)
    System.err.flush()
  }
) {
  private var frameIndex = 0

  /**
   * Advances the spinner by one frame and rewrites the status line to show [status].
   *
   * @param status the current agent status to display
   */
  fun update(status: AgentStatus) {
    val frame = SPINNER_FRAMES[frameIndex % SPINNER_FRAMES.size]

    frameIndex++
    write("\r$frame ${status.label()}$CLEAR_TO_END_OF_LINE")
  }

  /** Erases the status line, leaving the cursor at the start of an empty line. */
  fun clear() {
    write("\r$CLEAR_TO_END_OF_LINE")
  }
}
