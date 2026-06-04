package com.commonsware.knosh.app

import com.commonsware.knosh.api.AgentRunConfig
import com.commonsware.knosh.api.KnoshApi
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
import net.orandja.ktm.render
import net.orandja.ktm.toMustacheDocument
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/**
 * Knosh subcommand backing a single file-defined command.
 *
 * The Markdown body in [command] is the prompt. The `agent` frontmatter value is the default agent ID, but `--agentId`
 * overrides it. All [PromptedCommand] options apply. Options declared in [CommandSpec.options] are registered
 * dynamically with Clikt at construction time and their parsed values are available via [optionDelegates].
 *
 * @param command the parsed file-defined command this instance executes
 * @param sinkFactory creates the [LogSink] for this run; override in tests
 * @param executor runs the prompt against the agent; injected for testing
 */
internal class FilePromptedCommand(
  private val command: CommandSpec,
  sinkFactory: (logDir: Path?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  },
  private val executor: suspend (String, String, CoroutineScope, AgentRunConfig) -> String? =
    { prompt, agentId, scope, config ->
      KnoshApi(scope).use { api -> api.runPrompt(prompt, agentId, config) }
    },
) : PromptedCommand(name = command.name, sinkFactory = sinkFactory) {
  override fun help(context: Context): String = command.description ?: "Run the '${command.name}' file-defined command."

  /** Optional agent ID override; falls back to the value in the command's frontmatter when absent. */
  val agentIdOption: String? by
    option("--agentId", help = "Override the agent ID from the command file. Default: '${command.agentId}'.")

  /** Collect trailing positional arguments. */
  val extraArgs: List<String> by argument("extra").multiple()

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

    val resolvedAgent = agentIdOption ?: command.agentId
    val logContext = LogContext(mapOf("agentId" to resolvedAgent, "requestId" to UUID.randomUUID().toString()))
    val scope = CoroutineScope(SupervisorJob())
    val templateContext =
      Ktm.ctx.make {
        for (spec in command.options.filterNot { it.multiple }) {
          @Suppress("UNCHECKED_CAST") val rawValue = (optionDelegates[spec.name] as OptionDelegate<Any?>).value
          when (spec.type) {
            OptionType.BooleanFlagType -> spec.name by (rawValue as Boolean)
            OptionType.IntType,
            OptionType.FloatType -> spec.name by (rawValue as Number?)?.toString()
            else -> spec.name by (rawValue as String?)
          }
        }
      }
    val template = command.promptBody.toMustacheDocument()

    try {
      withLogContext(logContext) {
        val response =
          executor(
            template.render(templateContext),
            resolvedAgent,
            scope,
            AgentRunConfig(
              logFullPrompts = logFullPrompts,
              logFullToolCalls = logFullToolCalls,
              maxIterations = maxIterations,
              retryPolicy = RetryPolicy(maxRetries, retryDelayMs, exponentialBackoff),
              temperature = temperature,
            ),
          )

        echo(response)
      }
    } finally {
      scope.cancel()
    }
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
        if (parent != null && !FileSystem.SYSTEM.exists(parent)) {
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
}
