package com.commonsware.knosh.commands

import dev.drewhamilton.poko.Poko

/** A single failure encountered while loading file-defined commands. */
public sealed interface CommandLoadError {
  /** The command name (filename without `.md`). */
  public val commandName: String

  /** A human-readable message describing the failure. */
  public val message: String

  /** The file's YAML frontmatter could not be parsed. */
  @Poko
  public class Malformed(override val commandName: String, public val reason: String) : CommandLoadError {
    override val message: String
      get() = "Command '$commandName' has malformed frontmatter: $reason"
  }

  /** The file's frontmatter is missing the required `agent` key. */
  @Poko
  public class MissingAgent(override val commandName: String) : CommandLoadError {
    override val message: String
      get() = "Command '$commandName' is missing the required 'agent' frontmatter key"
  }

  /** The `agent` key names an agent ID that is not present in the agents directory. */
  @Poko
  public class UnknownAgent(override val commandName: String, public val agentId: String) : CommandLoadError {
    override val message: String
      get() = "Command '$commandName' references unknown agent '$agentId'"
  }

  /** The filename (minus `.md`) matches a built-in command name. */
  @Poko
  public class DuplicateName(override val commandName: String) : CommandLoadError {
    override val message: String
      get() = "Command '$commandName' has the same name as a built-in command; rename the file"
  }

  /** The file could not be read from disk. */
  @Poko
  public class ReadFailed(override val commandName: String, public val reason: String) : CommandLoadError {
    override val message: String
      get() = "Command '$commandName' could not be read: $reason"
  }
}
