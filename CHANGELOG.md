# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- A new `--benchmark` flag on [`prompt`](commands/prompt.md), [`kdocs`](commands/kdocs.md), and
  file-defined commands prints a metrics summary to stderr after the run, showing token consumption,
  LLM call count, tool call count, and elapsed time. Example:
  `42,318 in / 1,205 out tokens · 6 LLM calls · 3 tool calls · 12.4 seconds`. The summary appears only
  when `--benchmark` is set and stderr is an interactive terminal. For commands that run multiple
  iterations (a file-defined command over a Cartesian product, or `kdocs` over several files), a single
  summary is printed at the end with token and call counts summed across all iterations. Token counts
  are omitted when the provider does not return usage metadata.
- A live status line is shown on stderr while an agent runs in an interactive terminal, cycling a
  Braille spinner through `starting…`, `calling model…`, and `running tool: <name>` as the run
  progresses. It is omitted when iterations run in parallel (`--parallel` greater than 1).
- New `defaultAgentId` field in `knosh.json` sets a project-wide fallback agent. When set, `--agentId` becomes optional for `prompt`, `kdocs`, and file-defined commands that do not declare `agent:` in their frontmatter.
- New `toolLimits` object in `knosh.json` makes the maximum size of tool responses configurable: `globMaxFiles` (default 100), `grepMaxMatches` (default 100), `textReadMaxBytes` (default 51200), and `webFetchMaxBytes` (default 131072). Each field name carries its unit of measure, and each value must be greater than zero. See the [configuration reference](reference/options.md#toollimits).
- New `toolLimits.grepMaxLineLength` (default 100000 characters) and `toolLimits.grepTimeoutMillis` (default 5000 ms) fields bound the [`grep`](tools/grep.md) tool's regex matching: lines are matched only within the first `grepMaxLineLength` characters, and the whole search aborts after `grepTimeoutMillis` of wall-clock time, returning partial results with a note. See [Limits](tools/grep.md#limits).
- `prompt` is now the default command. When the first argument is not a recognized subcommand name or a
  root-level flag (`--help`, `--version`), Knosh routes the invocation to `prompt` automatically. For example,
  `knosh "summarize this"` is equivalent to `knosh prompt "summarize this"`, and
  `knosh --agentId helper "hello"` is equivalent to `knosh prompt --agentId helper "hello"`.
  Running `knosh` with no arguments still prints root help.
- New `webFetch` object in `knosh.json` configures the SSRF egress policy for the [`web-fetch`](tools/web-fetch.md) tool: `allowedHosts` (default `[]`, meaning any host) restricts fetches to an explicit host allowlist, and `allowInternalHosts` (default `false`) controls whether a request may resolve to a loopback, link-local, site-local, any-local, multicast, or IPv6 unique-local address. See the [configuration reference](reference/options.md#webfetch).
- Knosh now warns on stderr at startup if the global config file (`~/.config/knosh/knosh.json`), its parent directory, the local config file (`.knosh.json`), or its parent directory is writable by other users on the system — a world-writable config lets a local attacker rewrite trusted settings such as the `webFetch` allowlist. The check is advisory only (Knosh does not refuse to start or alter permissions), flags only the world-writable bit (not group-writable), and is a silent no-op on non-POSIX filesystems. See [File permission advisory](reference/options.md#file-permission-advisory).

### Fixed

- Hardened the [`grep`](tools/grep.md) tool against pathological caller-supplied regexes (ReDoS): a wall-clock time budget (`toolLimits.grepTimeoutMillis`) can now abort a match already in progress, and a per-line input-length cap (`toolLimits.grepMaxLineLength`) bounds the characters fed to the matcher. A search that exceeds its time budget returns partial results with a note rather than hanging or erroring.
- Closed a path-traversal gap in filesystem-tool permission checks: `..` segments (and un-expanded `~`/`$HOME`) in a tool's path argument could previously reach files outside the intended boundary, because the permission check and the actual file resolution derived different values from the same raw string. Path resolution and normalization are now unified behind a single primitive shared by both the permission check and the filesystem tools, and the external-directory boundary is now containment-based: a path that resolves inside the working directory is always allowed, and a path that resolves outside must match an `external_directory` rule (see [Agents](reference/agents.md#external_directory)). Symlink (real-path) canonicalization is a deferred follow-up — this fix normalizes lexically only.
- Hardened the [`web-fetch`](tools/web-fetch.md) tool against SSRF: requests are now checked against a host allowlist (when configured) and, by default, refused if they resolve to a loopback, link-local (including the `169.254.169.254` cloud-metadata address), site-local, any-local, multicast, or IPv6 unique-local address. The tool now follows redirects manually instead of relying on automatic client redirects, re-checking every redirect hop against the same policy (capped at 5 hops), so an allowlisted URL cannot redirect its way into a disallowed internal address. Configurable via the new `webFetch` object; see [Security / SSRF](tools/web-fetch.md#security-ssrf). DNS-rebinding / TOCTOU hardening is a documented, deferred limitation — not addressed by this fix.

### Changed

- The [`web-fetch`](tools/web-fetch.md) tool now caps the **returned content** (after HTML-to-Markdown/text conversion) at `webFetchMaxBytes` UTF-8 bytes — 128 KB (≈32K tokens) by default — instead of capping the raw download at 5 MB. A 5 MB internal limit still bounds how many raw bytes are read from the network.
- Internal API: all environment access (`user.home`, `user.dir`, environment variables) now flows through `RuntimeContext`, which gains `userHome` and `envLookup` fields. The `defaultGlobalConfigFile`, `defaultLocalConfigFile`, `defaultGlobalAgentsDir`, and `defaultGlobalCommandsDir` values became functions taking a `RuntimeContext`; `writeDefaultConfig`, `createGlobalAgentsDir`, `createGlobalCommandsDir`, and `initKnoshConfig` now take a `RuntimeContext` instead of a `FileSystem`; and the `envLookup` parameter was removed from `AIAgentFactory.buildAgent`. No CLI behavior changes.
- Internal API: per-provider knowledge in `AIAgentFactory` (the provider and model-definition maps, the executor's LLM-client list, the missing-API-key error path, and the config-key list in its error message) is now derived from a single internal `ProviderDescriptor` list. Adding an LLM provider is one descriptor entry plus its `KnoshConfig` API-key field. No CLI behavior changes.
- Internal API: the per-run agent configuration is split in two. `AgentRunConfig` moved from `com.commonsware.knosh.api` to `com.commonsware.knosh.agents` and now carries only agent-execution knobs (`logFullToolCalls`, `maxIterations`, `allowedToolIds`, `temperature`, `commandPermissions`, `commandExternalDirectories`), with `commandPermissions`/`commandExternalDirectories` now non-nullable and defaulting to empty maps. A new `com.commonsware.knosh.api.PromptRunConfig` carries the API-layer concerns (`logFullPrompts`, `retryPolicy`). `AIAgentFactory.buildAgent` now takes an `AgentRunConfig` plus standalone test seams instead of a flat parameter list, and `KnoshApi.runPrompt` takes `agentConfig` and `promptConfig` as two separate parameters. No CLI behavior changes.

## [0.2.0] - 2026-06-19

### Added

- File-defined commands, where you can wrap up a prompt with some YAML frontmatter and be able to readily reuse that prompt. See the documentation for more.
- `knosh update` will install pre-packaged file-based commands, or update them with newer ones from the current installed copy of Knosh.
- Proof-of-concept `review-plan` and `review-gradle-license` file-defined commands are packaged in this version of Knosh.
- New `commandsDir` field in `knosh.json` to relocate the commands directory.
- `list-tools` command to list all registered tools, their write-capability, and per-agent access rules

### Changed

- **Breaking:** `knosh kdocs --parallel` is now an integer-valued option (`--parallel N`) instead of a boolean flag. Valid range is `[1, 32]`; the default when omitted is `1` (sequential, equivalent to today's behavior when `--parallel` was absent). Invocations that previously passed `--parallel` without a value will fail with a parse error and must be updated to `--parallel N`.

## [0.1.0] - 2026-05-25

### Added

- `init --global` now creates an empty `agents/` directory at `~/.config/knosh/agents/` in addition to writing the config file
- `init` command to write a default `knosh.json` config file, with `--global` flag for writing to `~/.config/knosh/knosh.json`
- `list-agents` command to list available agents in the configured agents directory
- `kdocs` command to iterate over supplied source files and update their KDoc comments using an LLM
- `prompt` command (formerly `agent`) to run a one-shot LLM prompt using a named agent
- Agent configuration via Markdown files with YAML frontmatter (model, temperature, tool permissions, system prompt)
- Twelve built-in tools: `file-info`, `get-working-directory`, `glob`, `grep`, `list-directory-tree`, `text-read`, `web-fetch`, `create-directory`, `delete-file`, `move-content`, `text-edit`, `text-write`
- Support for multiple LLM providers via [Koog](https://github.com/JetBrains/koog): Anthropic, Mistral, OpenAI, and Ollama
- Per-agent and per-command temperature overrides via `--temperature` CLI option
- `--max-iterations` option to cap the number of LLM tool-call cycles per run
- Retry policy for transient LLM and network errors, including Ollama-specific retries
- Tool-call logging with optional full-content logging via `--log-full-tool-calls`
- `--log-full-prompts` option to log full prompt content for debugging
- Rich terminal output via Mordant (Markdown rendering in TTY; plain text elsewhere)
- Global and project-local `knosh.json` config with optional per-provider API keys
- Functional test suite running against a local Ollama instance

[0.2.0]: https://codeberg.org/commonsguy/knosh/src/tag/0.2.0
[0.1.0]: https://codeberg.org/commonsguy/knosh/src/tag/0.1.0
