---
icon: lucide/history
---

# Release History

## Unreleased

### Added

- New [`defaultAgentId`](reference/options.md#defaultagentid) field in `knosh.json` sets a project-wide fallback agent. When set, `--agentId` becomes optional for [`prompt`](commands/prompt.md), [`kdocs`](commands/kdocs.md), and [file-defined commands](commands/file-defined-commands.md) that do not declare `agent:` in their frontmatter. The explicit `--agentId` option still takes precedence when supplied.
- [`init --global`](commands/init.md) now creates an empty `agents/` directory at `~/.config/knosh/agents/` in addition to writing the config file
- [`init`](commands/init.md) command to write a default `knosh.json` config file, with `--global` flag for writing to `~/.config/knosh/knosh.json`
- [`list-agents`](commands/list-agents.md) command to list available agents in the configured agents directory
- [`kdocs`](commands/kdocs.md) command to iterate over supplied source files and update their KDoc comments using an LLM
- [`prompt`](commands/prompt.md) command to run a one-shot LLM prompt using a named agent
- [Agent configuration](reference/agents.md) via Markdown files with YAML frontmatter (model, temperature, tool permissions, system prompt)
- Twelve [built-in tools](tools/index.md) covering filesystem navigation, file I/O, and web access
- Support for multiple LLM providers via [Koog](https://github.com/JetBrains/koog): Anthropic, Mistral, OpenAI, and Ollama
- Per-agent and per-command temperature overrides via `--temperature` CLI option
- `--max-iterations` option to cap the number of LLM tool-call cycles per run
- Retry policy for transient LLM and network errors, including Ollama-specific retries
- Tool-call logging with optional full-content logging via `--log-full-tool-calls`
- `--log-full-prompts` option to log full prompt content for debugging
- Rich terminal output via Mordant (Markdown rendering in TTY; plain text elsewhere)
- Global and project-local `knosh.json` [config](reference/options.md) with optional per-provider API keys
- Hermetic functional test suite using Koog's `MockPromptExecutor` and `okio.fakefilesystem.FakeFileSystem`; no live Ollama instance required
