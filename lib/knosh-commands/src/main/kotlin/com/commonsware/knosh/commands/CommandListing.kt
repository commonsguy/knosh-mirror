package com.commonsware.knosh.commands

import dev.drewhamilton.poko.Poko

/**
 * A single entry in a [CommandListing].
 *
 * @property name the command name
 * @property description the command's help text, or `null` if absent
 * @property agentId the agent ID the command is bound to, or `null` when the command file does not declare an `agent`
 *   (in which case the user must supply `--agentId` at invocation)
 */
@Poko
public class CommandListingEntry(public val name: String, public val description: String?, public val agentId: String?)

/**
 * The result of listing all file-defined commands.
 *
 * @property commandsDir the resolved commands directory path string
 * @property commands the list of commands, sorted by name
 */
@Poko public class CommandListing(public val commandsDir: String, public val commands: List<CommandListingEntry>)
