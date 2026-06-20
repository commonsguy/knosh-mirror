# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- After each successful [`prompt`](commands/prompt.md) or file-defined command run, a metrics
  summary line is printed to stderr showing token consumption, LLM call count, tool call count,
  and elapsed time. Example: `42,318 in / 1,205 out tokens · 6 LLM calls · 3 tool calls · 12.4 seconds`.
  The line is shown only when running in an interactive terminal, so it does not appear when output
  is redirected or piped. Token counts are omitted when the provider does not return usage metadata;
  elapsed time is always shown.
- New `defaultAgentId` field in `knosh.json` sets a project-wide fallback agent. When set, `--agentId` becomes optional for `prompt`, `kdocs`, and file-defined commands that do not declare `agent:` in their frontmatter.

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
