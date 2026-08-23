package com.commonsware.knosh.app

import ai.koog.agents.core.tools.ToolRegistry
import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.McpSessions
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.api.RetryPolicy
import com.commonsware.knosh.commands.CommandOptionSpec
import com.commonsware.knosh.commands.CommandSpec
import com.commonsware.knosh.commands.OptionType
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.GroupableOption
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.OptionDelegate
import com.github.ajalt.clikt.parameters.options.OptionWithValues
import com.github.ajalt.clikt.parameters.options.check
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.float
import com.github.ajalt.clikt.parameters.types.int
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.coroutines.withLogContext
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.orandja.ktm.Ktm
import net.orandja.ktm.base.MDocument
import net.orandja.ktm.render
import net.orandja.ktm.toMustacheDocument
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

private const val PARALLEL_MAX = 32

/**
 * Knosh subcommand backing a single file-defined command.
 *
 * The Markdown body in [command] is the prompt. The `agent` frontmatter value is the default agent ID, but `--agentId`
 * overrides it. All [PromptedCommand] options apply. Options declared in [CommandSpec.options] are registered
 * dynamically with Clikt at construction time and their parsed values are available via [optionDelegates].
 *
 * @param command the parsed file-defined command this instance executes
 * @param fileSystem the [FileSystem] used for reading and writing files; override in tests
 * @param defaultAgentId the agent ID from `defaultAgentId` in `knosh.json`; used when neither `--agentId` nor the
 *   command file's `agent` frontmatter provides one; `null` when not configured
 * @param sinkFactory creates the [LogSink] for this run; override in tests
 * @param interactive when `true`, stderr is treated as an interactive terminal; set to `false` in tests to suppress
 *   status output
 * @param executor runs the prompt against the agent; injected for testing
 * @param mcpSessionsOpener opens the MCP sessions for a run; see [PromptedCommand]; substituted in tests
 * @param mcpSessionsCloser closes a run's MCP sessions; see [PromptedCommand]; substituted in tests
 */
internal class FilePromptedCommand(
  private val command: CommandSpec,
  private val fileSystem: FileSystem = FileSystem.SYSTEM,
  defaultAgentId: String? = null,
  sinkFactory: (logDir: Path?, formatter: LogEventFormatter) -> LogSink = ::defaultSinkFactory,
  interactive: Boolean = consoleIsInteractive(),
  private val executor: AgentPromptExecutor = agentPromptExecutor(),
  mcpSessionsOpener: suspend (agentId: String, scope: CoroutineScope) -> McpSessions = ::defaultOpenMcpSessions,
  mcpSessionsCloser: suspend (McpSessions) -> Unit = ::defaultCloseMcpSessions,
) :
  PromptedCommand(
    name = command.name,
    defaultAgentId = defaultAgentId,
    sinkFactory = sinkFactory,
    interactive = interactive,
    mcpSessionsOpener = mcpSessionsOpener,
    mcpSessionsCloser = mcpSessionsCloser,
  ) {
  override fun help(context: Context): String = command.description ?: "Run the '${command.name}' file-defined command."

  /**
   * Optional agent ID override. When the command file declares an `agent` in its frontmatter, this option overrides
   * that default. When neither the command file nor `defaultAgentId` in `knosh.json` provides an agent, this option is
   * **required**; [run] fails with a [com.github.ajalt.clikt.core.UsageError] when it is absent.
   */
  val agentIdOption: String? by
    option(
      "--agentId",
      help =
        when {
          command.agentId != null -> "Override the agent ID from the command file. Default: '${command.agentId}'."
          defaultAgentId != null -> "Override the default agent '${defaultAgentId}' (from knosh.json)."
          else ->
            "Agent ID to use. Required because the '${command.name}' command file does not declare an 'agent' in its frontmatter."
        },
    )

  /** Collect trailing positional arguments. */
  val extraArgs: List<String> by argument("extra").multiple()

  /**
   * When `true` and [CommandSpec.outputFile] is set, prints each iteration's LLM response to stdout in Markdown format
   * instead of writing to disk. Has no effect when [CommandSpec.outputFile] is not set.
   */
  val dryRun: Boolean by
    option(
        "--dry-run",
        help =
          "Preview outputFile results to stdout instead of writing to disk. Has no effect when outputFile is not set.",
      )
      .flag()

  /**
   * Maximum number of concurrent Cartesian-product iterations. Overrides the `parallel` frontmatter key. Must be in
   * `[1, $PARALLEL_MAX]`. Requires [CommandSpec.outputFile] to be set when greater than `1`.
   */
  val parallelOption: Int? by
    option(
        "--parallel",
        help = "Maximum number of concurrent iterations (1..$PARALLEL_MAX). Overrides frontmatter 'parallel'.",
      )
      .int()
      .check("parallel must be in [1, $PARALLEL_MAX]") { it in 1..PARALLEL_MAX }

  /**
   * Parsed values for each option declared in [CommandSpec.options], keyed by option name (without `--`). Values are
   * set by Clikt during argument parsing and accessible after [run] begins.
   */
  val optionDelegates: Map<String, OptionDelegate<*>>

  init {
    optionDelegates = command.options.associate { spec -> spec.name to buildAndRegisterOption(spec) }
  }

  override suspend fun run() {
    super.run()

    val resolvedAgent =
      agentIdOption
        ?: command.agentId
        ?: defaultAgentId
        ?: run {
          currentContext.fail(
            "--agentId: required because the '${command.name}' command file does not declare an 'agent' in its frontmatter"
          )
        }
    val logContext = LogContext(mapOf("agentId" to resolvedAgent, "requestId" to UUID.randomUUID().toString()))
    val scope = CoroutineScope(SupervisorJob())
    val scalarBindings = scalarBindings()
    val template = command.promptBody.toMustacheDocument()
    val dims = multipleDimensions()
    val combinations = cartesianProduct(dims)
    val effectiveParallel = parallelOption ?: command.parallel ?: 1
    val effectiveTemperature = temperature ?: command.temperature

    if (effectiveParallel > 1 && command.outputFile == null) {
      currentContext.fail("--parallel > 1 requires the command to declare an outputFile (got null)")
    }

    val statusLine = newStatusLine(effectiveParallel)
    val benchmarkStart = System.currentTimeMillis()

    try {
      val metrics =
        withLogContext(logContext) {
          withMcpSessions(resolvedAgent, scope) { sessions ->
            parallelMap(combinations.withIndex().toList(), effectiveParallel) { (index, combo) ->
              runIteration(
                index,
                combo,
                scalarBindings,
                template,
                resolvedAgent,
                scope,
                effectiveTemperature,
                sessions.toolRegistry,
                statusLine,
              )
            }
          }
        }

      emitBenchmark(benchmarkStart, metrics)
    } finally {
      scope.cancel()
    }
  }

  private suspend fun runIteration(
    index: Int,
    combo: List<Pair<String, String>>,
    scalarBindings: List<Pair<String, Any?>>,
    template: MDocument,
    resolvedAgent: String,
    scope: CoroutineScope,
    effectiveTemperature: Double?,
    mcpTools: ToolRegistry,
    statusLine: StatusLine?,
  ): AgentRunMetrics? {
    val templateContext =
      Ktm.ctx.make {
        for ((name, value) in scalarBindings) when (value) {
          is Boolean -> name by value
          else -> name by (value as String?)
        }
        for ((name, value) in combo) name by value
      }
    var capturedMetrics: AgentRunMetrics? = null
    val response =
      executor(
        template.render(templateContext),
        resolvedAgent,
        scope,
        AgentRunConfig(
          logFullToolCalls = logFullToolCalls,
          maxIterations = maxIterations,
          temperature = effectiveTemperature,
          commandPermissions = command.permissions,
          commandExternalDirectories = command.externalDirectories,
        ),
        PromptRunConfig(
          logFullPrompts = logFullPrompts,
          retryPolicy = RetryPolicy(maxRetries, retryDelayMs, exponentialBackoff),
        ),
        mcpTools,
        { capturedMetrics = it },
        statusLine?.let { line -> { line.update(it) } },
      )
    val outPath = command.outputFile?.let { resolveOutputPath(it, scalarBindings, combo) }

    statusLine?.clear()

    if (outPath != null && dryRun) {
      echo("# Output File: `$outPath`")
      echo("")
      echo("```")
      echo(response.orEmpty())
      echo("```")
      echo("")
    } else if (outPath != null) {
      fileSystem.write(outPath.toPath()) { writeUtf8(response.orEmpty()) }
    } else {
      if (index > 0) echo("")
      echo(response)
    }

    return capturedMetrics
  }

  /**
   * Builds a Clikt [OptionDelegate] from [spec] and registers it with this command.
   *
   * @param spec the option specification to build from
   * @return the registered delegate whose [OptionDelegate.value] holds the parsed value after parsing
   */
  private fun buildAndRegisterOption(spec: CommandOptionSpec): OptionDelegate<*> {
    val delegate =
      when (val type = spec.type) {
        is OptionType.StringType -> applyCardinality(option("--${spec.name}", help = spec.help.orEmpty()), spec)
        is OptionType.IntType -> applyCardinality(option("--${spec.name}", help = spec.help.orEmpty()).int(), spec)
        is OptionType.FloatType -> applyCardinality(option("--${spec.name}", help = spec.help.orEmpty()).float(), spec)
        is OptionType.BooleanFlagType -> option("--${spec.name}", help = spec.help.orEmpty()).flag()
        is OptionType.ChoiceType ->
          @Suppress("SpreadOperator")
          applyCardinality(
            option("--${spec.name}", help = spec.help.orEmpty()).choice(*type.choices.toTypedArray()),
            spec,
          )
        is OptionType.FileType -> buildFileOption(spec)
      }

    registerOption(delegate as GroupableOption)

    return delegate
  }

  private fun buildFileOption(spec: CommandOptionSpec): OptionDelegate<*> =
    applyCardinality(
      option("--${spec.name}", help = spec.help.orEmpty()).convert("PATH") { value ->
        val path = value.toPath()
        val parent = path.parent

        if (parent != null && !fileSystem.exists(parent)) {
          fail("parent directory does not exist: $parent")
        }
        value
      },
      spec,
    )

  private fun <T> applyCardinality(option: OptionWithValues<T?, T, T>, spec: CommandOptionSpec): OptionDelegate<*> =
    when {
      spec.multiple -> option.multiple(required = spec.required)
      spec.required -> option.required()
      else -> option
    }

  private fun stringifyValue(spec: CommandOptionSpec, rawValue: Any?): String? =
    when (spec.type) {
      OptionType.IntType,
      OptionType.FloatType -> (rawValue as Number?)?.toString()
      else -> rawValue as String?
    }

  private fun multipleDimensions(): List<Pair<String, List<String>>> {
    val dims = mutableListOf<Pair<String, List<String>>>()

    for (spec in command.options.filter { it.multiple }) {
      @Suppress("UNCHECKED_CAST") val values = (optionDelegates[spec.name] as OptionDelegate<List<Any?>>).value
      val strings = values.mapNotNull { stringifyValue(spec, it) }

      if (strings.isNotEmpty()) dims += spec.name to strings
    }

    val extraKey = command.trailingArgsName ?: "__extra"

    if (extraArgs.isNotEmpty()) dims += extraKey to extraArgs

    return dims
  }

  private fun scalarBindings(): List<Pair<String, Any?>> =
    command.options
      .filterNot { it.multiple }
      .map { spec ->
        @Suppress("UNCHECKED_CAST") val rawValue = (optionDelegates[spec.name] as OptionDelegate<Any?>).value
        val bound: Any? =
          when (spec.type) {
            OptionType.BooleanFlagType -> rawValue as Boolean
            OptionType.IntType,
            OptionType.FloatType -> (rawValue as Number?)?.toString()
            else -> rawValue as String?
          }

        spec.name to bound
      }

  private fun cartesianProduct(dims: List<Pair<String, List<String>>>): List<List<Pair<String, String>>> =
    dims.fold(listOf(emptyList())) { acc, (name, values) ->
      acc.flatMap { combo -> values.map { combo + (name to it) } }
    }

  private fun resolveOutputPath(
    outputFile: String,
    scalarBindings: List<Pair<String, Any?>>,
    combo: List<Pair<String, String>>,
  ): String {
    if (command.options.any { it.multiple && it.name == outputFile }) {
      return combo.first { it.first == outputFile }.second
    }

    val ctx =
      Ktm.ctx.make {
        for ((name, value) in scalarBindings) when (value) {
          is Boolean -> name by value
          else -> name by (value as String?)
        }
        for ((name, value) in combo) name by value
      }

    return outputFile.toMustacheDocument().render(ctx)
  }
}
