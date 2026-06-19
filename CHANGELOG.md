# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Fixed

- Bundled file-defined commands `review-plan` and `review-gradle-licenses` no longer require post-install hand-editing to add an `agent` frontmatter key. After `knosh update` installs them, `knosh --help` and `knosh <command>` work as long as the user supplies `--agentId` at invocation.

### Changed

- **Breaking:** The `agent` frontmatter key in file-defined commands is now optional. `CommandSpec.agentId` and `CommandListingEntry.agentId` are now `String?` instead of `String`. The `CommandLoadError.MissingAgent` sealed-interface variant has been removed; the loader no longer raises an error when `agent` is absent, blank, whitespace-only, or YAML null. When the command file does not declare `agent`, the user must supply `--agentId` at invocation; a Clikt `validate { }` block on `--agentId` produces an option-level usage error ("Error: invalid value for --agentId: required because the '<name>' command file does not declare an 'agent' in its frontmatter") when neither source supplies an agent. `knosh list-commands` renders such commands with `agent: (none — pass --agentId at invocation)`.

### Added

- File-defined commands: new optional `version:` frontmatter key. The value is a [Semantic Versioning 2.0.0](https://semver.org/spec/v2.0.0.html) string (e.g. `0.2.0`). Invalid or absent values are tolerated at load time (graceful degrade). Used by `knosh update` to decide when to refresh an on-disk copy.
- New `knosh update` subcommand. Refreshes the commands directory with the bundled commands shipped in the current Knosh release. Installs missing bundled commands (use `--no-install` to skip), replaces older on-disk copies with newer bundled copies, and leaves on-disk copies that have no `version:` alone (assumed user-modified). Use `--dry-run` to preview without writing.
- Bundled command `review-plan.md` now declares `version: 0.2.0`.
- Build: new `:knosh-cli:validateBundledCommands` Gradle task (wired into `check`) that fails the build if any bundled command's frontmatter is missing or has an invalid `version:` field.
- File-defined commands: new `temperature:` frontmatter key sets the sampling temperature for the command's LLM calls. Must be in `[0.0, 2.0]`. `--temperature` on the command line overrides the frontmatter value; if neither is supplied, the agent configuration's temperature is used.
- File-defined commands: new `parallel:` frontmatter key sets the maximum number of concurrent iterations across the command's Cartesian product of `multiple`-option values. Must be in `[1, 32]`. `--parallel N` on the command line overrides the frontmatter value; the default is `1` (sequential). When `parallel > 1`, the command must declare an `outputFile`; running `parallel > 1` against stdout is rejected at run start.
- `knosh init --global` now installs pre-packaged file-defined commands into `~/.config/knosh/commands/`. Only missing files are written; existing files are never overwritten. Re-running `knosh init --global` after upgrading picks up any newly bundled commands. The first bundled command is `review-plan.md`.
- File-defined commands: new `permission:` frontmatter key enforces per-tool access rules for a specific command. Uses the same syntax as agent permissions (tool-level `allow`/`deny`, path-pattern rules, and `external_directory` restrictions). Both the agent's permissions and the command's permissions must allow a tool invocation for it to proceed.
- File-defined commands: new `trailingArgsName` frontmatter key customises the Mustache context key used for trailing positional arguments. Defaults to `__extra` when absent. A load-time error is raised if the value conflicts with a declared option name.
- File-defined commands: new `outputFile` frontmatter key directs each iteration's LLM output to a file instead of stdout. The value must either exactly match the name of a `multiple` option (its per-iteration value becomes the output path) or be a Mustache template (rendered with the same context as the prompt). Existing files are overwritten silently. A load-time validation error is raised if the value matches neither form.
- File-defined commands: new `--dry-run` flag. When `outputFile` is set, prints each iteration's LLM response to stdout as a Markdown header and fenced code block instead of writing to disk. Has no effect when `outputFile` is not set.
- File-defined commands: `multiple` options (and trailing positional `extraArgs`) now drive prompt iteration. The prompt template is rendered once per element of the Cartesian product of all `multiple`-option value lists. Each iteration's value is bound into the Mustache context under the option's name; trailing positional arguments are bound under the reserved name `__extra`. Empty `multiple`-option lists are dropped from the product, so a command with no `multiple` values supplied still renders exactly once. All responses are printed to stdout separated by a blank line. The option name `__extra` is reserved and rejected at YAML load time.
- File-defined commands: the prompt body is now a [Mustache](https://mustache.github.io/) template. Scalar (non-`multiple`) option values are injected into the template context by option name, so `{{ optionName }}` in the prompt body is replaced with the value supplied via `--optionName`. String, int, float, choice, and file option values are interpolated as text; boolean flag options control `{{#flag}}…{{/flag}}` sections (present = section renders; absent = section is suppressed).
- File-defined commands can now declare typed CLI options in their YAML frontmatter via an `options` sequence. Each entry specifies a `name`, `type` (`string`, `int`, `float`, `boolean`, `choice`, or `file`), optional `help` text, and `required`/`multiple` flags. Options are parsed and validated by the CLI at invocation time; their values will be made available to the prompt template in a future release.
- File-defined commands: drop Markdown files into `~/.config/knosh/commands/` to add new subcommands. Each file's body is the prompt; frontmatter selects the agent.
- `list-commands` subcommand to list file-defined commands.
- `init --global` now creates an empty `commands/` directory at `~/.config/knosh/commands/`.
- New `commandsDir` field in `knosh.json` to relocate the commands directory.
- `list-tools` command to list all registered tools, their write-capability, and per-agent access rules
- New `com.commonsware.knosh.common.RuntimeContext` class consolidates cross-cutting runtime concerns (currently `fileSystem`; future revisions will add `workingDir`, `userHome`, etc.). Inject once via `AIAgentFactory(context = RuntimeContext(...))` or `buildRootCommand(context = ...)`.

### Changed

- **Breaking:** `knosh kdocs --parallel` is now an integer-valued option (`--parallel N`) instead of a boolean flag. Valid range is `[1, 32]`; the default when omitted is `1` (sequential, equivalent to today's behavior when `--parallel` was absent). Invocations that previously passed `--parallel` without a value will fail with a parse error and must be updated to `--parallel N`.
- Functional tests no longer require a live Ollama instance. The `:functional-tests` module now uses Koog's `MockPromptExecutor` (via `ai.koog:agents-test`) to script LLM responses, runs all file I/O against an `okio.fakefilesystem.FakeFileSystem`, and uses an in-process Ktor server for the `web-fetch` test. The suite is hermetic and runs as part of the standard `./gradlew check`.
- Remaining `java.io` / `java.nio.file` filesystem I/O migrated to okio. `WebFetchTool` replaces `ByteArrayOutputStream` with `okio.Buffer`. `FileSink` (the CLI log-file writer) now accepts `okio.Path` and writes via `FileSystem.appendingSink`, making `FileSystem` injectable. The `--log-dir` option in `PromptedCommand` (and all subcommands) now resolves to `okio.Path`. Justified holdovers unchanged: `java.io.IOException` catches (okio throws these on JVM), `java.io.Closeable` implementations, the NIO glob-pattern matcher in `FileSearch.kt`, and the NIO metadata fallback in `FileInfoTool.kt`.
- Filesystem I/O in `:lib:knosh-tools` migrated from `java.nio.file` to injected `okio.FileSystem`, enabling full unit-test coverage via `FakeFileSystem` without touching real disk. `RuntimeContext` gains a `workingDir: okio.Path` field (defaulting to `System.getProperty("user.dir")`) that replaces all `System.getProperty("user.dir")` calls in tool implementations. All ten tool constructors now accept a `RuntimeContext` parameter alongside the existing `CoroutineDispatcher`. `FileInfoTool` retains thin NIO calls (wrapped in `try/catch`) for the four fields not available in `okio.FileMetadata`: `creationTime`, `isSymbolicLink`, `readable`, and `writable`; these fields output `"N/A"` when the path does not exist on real disk.
- Test coverage improved and koverGate thresholds raised
- `:lib:knosh-commands` kover configuration now excludes the two YAML DTOs (`CommandFrontmatter`, `OptionEntryDto`) and their `$*` synthetic inner classes by fully qualified name. The kotlinx.serialization compiler plugin emits synthetic deserialization constructors that JaCoCo cannot meaningfully attribute to user behavior; excluding them lets the gate measure only code we own. Branch and instruction thresholds restored to 94% / 98%.
- `initKnoshConfig` no longer declares a default for its `fileSystem` parameter; callers (currently only `:knosh-cli`'s `Init` subcommand) pass `FileSystem.SYSTEM` explicitly. This eliminates an uncovered synthetic default-parameter accessor in `:lib:knosh-api`.
- Filesystem I/O in `:lib:knosh-agents` migrated from `java.nio.file` to injected `okio.FileSystem`, enabling full test coverage via `FakeFileSystem` without touching the real filesystem
- Filesystem I/O in `:lib:knosh-commands` migrated from `java.nio.file` to injected `okio.FileSystem`, enabling full test coverage via `FakeFileSystem` without touching the real filesystem.
- `AIAgentFactory`'s constructor parameter `fileSystem: FileSystem = FileSystem.SYSTEM` is replaced by `context: RuntimeContext = RuntimeContext()`. The new `context` property exposes the same `FileSystem` (and, in future releases, additional runtime concerns) to consumers such as `KnoshApi`.
- The `testAgentsDir` / `testCommandsDir` test-override parameters are removed from `AIAgentFactory.{buildAgent, listAgents, listKnownAgentIds, resolveCommandsDir, listAgentPermissions}`, `KnoshApi.{listAgents, listTools, loadCommandSpecs, listCommandSpecs}`, and `buildRootCommand`. Tests now inject a `RuntimeContext(fileSystem = okio.fakefilesystem.FakeFileSystem())` via the `AIAgentFactory` (or `buildRootCommand`) constructor instead.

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

[0.1.0]: https://codeberg.org/commonsguy/knosh/src/tag/0.1.0
