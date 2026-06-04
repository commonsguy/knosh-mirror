---
icon: lucide/file-text
---

# File-Defined Commands

Add new Knosh subcommands by dropping Markdown files into your commands directory — no code required.

## Overview

A file-defined command is a Markdown file with YAML frontmatter that lives in the commands directory (default: `~/.config/knosh/commands/`). When Knosh starts, it loads every `.md` file in that directory and registers each one as a new subcommand. The file's body becomes the prompt sent to the agent.

## File Location

By default, command files live in:

```
~/.config/knosh/commands/
```

You can change this by setting `commandsDir` in your `knosh.json` config file.

Run `knosh init --global` to create both the config file and the commands directory in one step.

## File Format

Each command file is a Markdown file with a YAML frontmatter block:

```markdown
---
agent: my-agent
description: A brief description of what this command does
---

The body of this file is the prompt sent to the agent.
You can write whatever instructions you need here.
```

### Frontmatter Keys

`agent` *(required)*
:   The agent ID to use for this command. Must match a `.md` filename (without extension) in your agents directory. Use [`list-agents`](list-agents.md) to see available agents.

`description` *(optional)*
:   A short description shown in `--help` output and by [`list-commands`](list-commands.md).

`options` *(optional)*
:   A sequence of option definitions. Each option is a YAML mapping with the following keys:

    | Key | Required | Description |
    |-----|----------|-------------|
    | `name` | yes | Option name, without the `--` prefix. Becomes `--<name>` on the CLI. |
    | `type` | yes | Value type: `string`, `int`, `float`, `boolean`, `choice`, or `file`. |
    | `help` | no | Help text shown in `--help` output. |
    | `required` | no | When `true`, the CLI fails if the option is not supplied. Default: `false`. Ignored for `boolean`. |
    | `multiple` | no | When `true`, the option may be supplied multiple times; values are collected as a list. Default: `false`. Ignored for `boolean`. |
    | `choices` | when `type: choice` | List of accepted values. Required and must be non-empty when `type` is `choice`. |

    **Type reference:**

    | Type | CLI value | Notes |
    |------|-----------|-------|
    | `string` | Any text | |
    | `int` | Integer | Rejects non-integer input |
    | `float` | Decimal number | |
    | `boolean` | *(flag — no value)* | Present = `true`; absent = `false`. `required` and `multiple` are ignored. |
    | `choice` | One of the listed values | Requires a `choices` list |
    | `file` | A filesystem path | The parent directory must exist; the file itself need not |

### Prompt Body as Mustache Template

The body of a command file is a [Mustache](https://mustache.github.io/) template. When the command runs, Knosh injects each scalar (non-`multiple`) option value into the template context using the option name as the key.

- **String, int, float, choice, file** — `{{ optionName }}` is replaced with the supplied value. If an optional option is absent, the tag renders as an empty string.
- **Boolean flags** — use `{{#flag}}…{{/flag}}` to include a section only when `--flag` is passed, and `{{^flag}}…{{/flag}}` for the inverse. The `{{ flag }}` interpolation tag always renders empty.

Example prompt body:

```markdown
Summarise `{{ file }}` in {{ format }} format.
{{#verbose}}Include a section-by-section breakdown.{{/verbose}}
{{#max-words}}Keep the summary within {{ max-words }} words.{{/max-words}}
```

### Command Name

The subcommand name is derived from the filename: the `.md` extension is stripped. For example, `review-pr.md` becomes the `review-pr` subcommand.

Command names must not conflict with Knosh's built-in commands (`init`, `kdocs`, `list-agents`, `list-commands`, `list-tools`, `prompt`). Files with conflicting names cause a hard error at startup.

## Running a File-Defined Command

```sh
knosh <command-name>
```

All of the [common options](index.md#action-command-common-options) apply: `--agentId`, `--max-iterations`, `--temperature`, retry flags, and logging flags.

### Overriding the Agent

The `agent` frontmatter value is the default. Override it at run time with `--agentId`:

```sh
knosh review-pr --agentId faster-agent
```

## Example

Create `~/.config/knosh/commands/review-pr.md`:

```markdown
---
agent: code-reviewer
description: Review the staged diff and suggest improvements
---

Review the staged changes in this git repository.

1. Use the grep and glob tools to understand the codebase structure.
2. Read the staged diff using the shell tool.
3. Identify potential bugs, style issues, and improvements.
4. Summarise your findings, grouped by severity.
```

Then run:

```sh
cd my-project
knosh review-pr
```

## Example with Options

Create `~/.config/knosh/commands/summarise.md`:

```markdown
---
agent: summariser
description: Summarise a file in the chosen format
options:
  - name: file
    help: Path to the file to summarise
    type: file
    required: true
  - name: format
    help: Output format
    type: choice
    choices: [markdown, plain, json]
  - name: max-words
    help: Maximum words in the summary
    type: int
  - name: verbose
    help: Include section-by-section breakdown
    type: boolean
---

Summarise `{{ file }}` in {{ format }} format.
{{#verbose}}Include a section-by-section breakdown.{{/verbose}}
{{#max-words}}Keep the summary within {{ max-words }} words.{{/max-words}}
```

Then run:

```sh
knosh summarise --file ./README.md --format markdown --verbose
```

## Failure Modes

Knosh validates all command files at startup, before any command runs. Any of the following will cause the CLI to exit with an error message and a non-zero exit code:

- **Malformed frontmatter** — the YAML block cannot be parsed or required keys are missing.
- **Missing agent** — the `agent` value does not match any file in the agents directory.
- **Duplicate name** — the filename conflicts with a built-in command or another command file.
- **Unreadable file** — the file cannot be read (permissions, I/O error).

!!! tip
    Use [`list-commands`](list-commands.md) to verify that your command files loaded correctly.
