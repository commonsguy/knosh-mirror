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

## Failure Modes

Knosh validates all command files at startup, before any command runs. Any of the following will cause the CLI to exit with an error message and a non-zero exit code:

- **Malformed frontmatter** — the YAML block cannot be parsed or required keys are missing.
- **Missing agent** — the `agent` value does not match any file in the agents directory.
- **Duplicate name** — the filename conflicts with a built-in command or another command file.
- **Unreadable file** — the file cannot be read (permissions, I/O error).

!!! tip
    Use [`list-commands`](list-commands.md) to verify that your command files loaded correctly.
