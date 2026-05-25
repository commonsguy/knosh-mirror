---
icon: lucide/wrench
---

# Tools

Tools are the actions an agent can take during a run. Knosh provides twelve built-in tools covering filesystem navigation, file reading and writing, and web access.

## Read-only tools

These tools never create, modify, or delete content. They are the only tools available to the [`kdocs`](../commands/kdocs.md) command.

| Tool | Description |
|------|-------------|
| [`file-info`](file-info.md) | Metadata for files and directories (size, timestamps, permissions) |
| [`get-working-directory`](get-working-directory.md) | The current working directory |
| [`glob`](glob.md) | Find files by name or pattern |
| [`grep`](grep.md) | Search file contents with a regex |
| [`list-directory-tree`](list-directory-tree.md) | Directory tree as an indented listing |
| [`text-read`](text-read.md) | Read a text file or directory listing |
| [`web-fetch`](web-fetch.md) | Fetch a URL as Markdown, HTML, or plain text |

## Write-capable tools

These tools create, modify, or delete content on the filesystem.

| Tool | Description |
|------|-------------|
| [`create-directory`](create-directory.md) | Create one or more directories |
| [`delete-file`](delete-file.md) | Delete one or more files |
| [`move-content`](move-content.md) | Move or rename a file or directory |
| [`text-edit`](text-edit.md) | Replace text in an existing file |
| [`text-write`](text-write.md) | Write or overwrite a file |

## Tool permissions

Each agent can restrict which tools it uses and which paths those tools may access. See the [`permission` section of the agent configuration reference](../reference/agents.md#permission) for details.
