package com.commonsware.koogler.app

import ai.koog.agents.core.agent.AIAgent
import ai.koog.prompt.executor.llms.all.simpleOllamaAIExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLMProvider.Companion
import ai.koog.prompt.llm.LLModel
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.prompt

/** The root CLI command for the Koogler application. */
public class KooglerCommand : SuspendingCliktCommand() {
    val prompt by option().prompt()

    /** Executes the command. */
    override suspend fun run() {
        val agent = AIAgent(
            promptExecutor = simpleOllamaAIExecutor("http://192.168.11.203:11434"),
            llmModel = LLModel(
                provider = LLMProvider.Ollama,
                id = "nemotron-3-nano:latest",
                capabilities = listOf(
                    LLMCapability.Temperature,
                    LLMCapability.Schema.JSON.Basic,
                    LLMCapability.Tools
                ),
                contextLength = 131_072,
            )
        )

        echo(agent.run(prompt))
    }
}

/**
 * Entry point for the Koogler application.
 *
 * @param args command-line arguments passed to the CLI
 */
public suspend fun main(args: Array<String>) {
    KooglerCommand().main(args)
}
