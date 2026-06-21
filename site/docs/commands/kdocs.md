---
icon: lucide/file-code-2
---

# `knosh kdocs`

Add and update KDoc comments in Kotlin source files using an AI agent.

## Synopsis

```sh
knosh kdocs [--agentId <id>] [options] FILES...
```

## Description

`kdocs` sends each listed Kotlin source file to the agent with instructions to add missing KDoc comments, update incomplete or outdated ones, and document parameters and return types on public functions. When the agent determines a file needs no changes, it is left untouched.

After all files are processed, `kdocs` prints a report listing which files were modified, which were unchanged, and which could not be processed.

Files are processed **sequentially** by default. Pass `--parallel N` to process up to `N` files concurrently, which is faster for large batches but interleaves log output.

## Options

`--agentId <id>`
:   The agent to use. Must match an agent filename (without `.md`) in the agents directory. Optional when `defaultAgentId` is set in `knosh.json`; required otherwise.

`FILES...` *(required)*
:   One or more Kotlin source file paths to process. Shell glob expansion is supported, so patterns like `src/**/*.kt` work as expected.

`--parallel <n>`
:   Process up to `n` files concurrently. Must be in `[1, 32]`. By default, files are processed one at a time.

### Execution

`--max-iterations <n>`
:   Maximum number of LLM API calls the agent may make per file. Default: `50`.

`--temperature <value>`
:   Sampling temperature in `[0.0, 1.0]`. Overrides the agent's configured value. The default when this option is omitted is `0.2`, which is lower than most agent configs — low enough to suppress preamble while still varying phrasing.

### Retries

`--max-retries <n>`
:   Number of times to retry a file after the agent returns an invalid response. Default: `0`. When a retry is triggered, the agent is told why the previous response was rejected.

`--retry-delay-ms <ms>`
:   Milliseconds to wait before each retry. Default: `0`.

`--exponential-backoff`
:   Double the retry delay on each attempt.

### Logging

`--log-dir <path>`
:   Directory to write log files. Each run appends to a `YYYY-MM-DD.log` file.

`--log-level <level>`
:   Minimum log severity: `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`. Default: `WARN`.

`--log-format <format>`
:   Log line format: `compact` (default), `default`, `json`, `pretty`.

`--log-full-prompts`
:   Log the full prompt and response instead of replacing long text with a character count.

`--log-full-tool-calls`
:   Log tool call arguments and results in full.

## Output

`kdocs` prints a Markdown-formatted report after processing all files:

```
## Modified (2)

- `/path/to/Foo.kt`
- `/path/to/Bar.kt`

## Not Modified (1)

- `/path/to/Baz.kt`

## Could Not Process (0)
```

Files listed under **Could Not Process** include the reason — for example, `File does not exist` or `No response from agent`.

## Examples

Process a single file:

```sh
knosh kdocs --agentId my-agent src/main/kotlin/Foo.kt
```

Process all Kotlin files in a directory tree:

```sh
knosh kdocs --agentId my-agent src/**/*.kt
```

Process a batch concurrently with retries:

```sh
knosh kdocs --agentId my-agent --parallel 4 --max-retries 2 --retry-delay-ms 1000 src/**/*.kt
```

Log the full prompts and responses for debugging:

```sh
knosh kdocs --agentId my-agent --log-dir logs --log-level DEBUG --log-full-prompts Foo.kt
```

!!! tip
    The agent reads the rest of the project to understand context when writing KDoc comments. Choose an agent configured with a model that has a large context window for best results on large codebases.

## Live status and benchmarking

When stderr is an interactive terminal and the command runs sequentially, a live status line shows
the agent's progress — a Braille spinner that cycles through `starting…`, `calling model…`, and
`running tool: <name>`. The status line is written to stderr and never interferes with output on
stdout. It is omitted when iterations run in parallel (`--parallel` greater than 1), to avoid
interleaving multiple spinners.

Add `--benchmark` to print a metrics summary to stderr after the run completes:

```
42,318 in / 1,205 out tokens · 6 LLM calls · 3 tool calls · 12.4 seconds
```

When the command runs multiple iterations, a single summary is printed at the end with token and
call counts summed across all iterations; the elapsed time is the wall-clock duration of the whole
run. The summary is printed only when `--benchmark` is set **and** stderr is an interactive terminal.
Token counts are omitted when the model provider does not report usage metadata.
