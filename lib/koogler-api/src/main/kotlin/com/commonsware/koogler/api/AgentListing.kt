package com.commonsware.koogler.api

import dev.drewhamilton.poko.Poko

/**
 * A lightweight summary of a single agent definition.
 *
 * @property name the agent identifier (filename without `.md`)
 * @property description an optional human-readable description from the agent's frontmatter
 * @property model the full model identifier in `provider/name` format (e.g. `anthropic/claude-sonnet-4-5`)
 */
@Poko public class AgentSummary(public val name: String, public val description: String?, public val model: String)

/**
 * A parse error encountered while reading an agent file during a directory listing.
 *
 * @property name the agent identifier derived from the filename (without `.md`)
 * @property message a human-readable description of the parse failure
 */
@Poko public class AgentError(public val name: String, public val message: String)

/**
 * The result of listing all agents in the configured agents directory.
 *
 * @property agentsDir the agents directory path as configured (e.g. `~/.config/koogler/agents`)
 * @property agents the list of valid, enabled agents found in [agentsDir], sorted by name; empty if the directory does
 *   not exist or contains no valid agent files
 * @property errors agent files that could not be parsed, sorted by name; empty when all files parsed successfully
 */
@Poko
public class AgentListing(
  public val agentsDir: String,
  public val agents: List<AgentSummary>,
  public val errors: List<AgentError> = emptyList(),
)
