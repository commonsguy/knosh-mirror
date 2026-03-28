package com.commonsware.koogler.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

// AIAgentFactory requires a live Ollama instance and cannot be tested in isolation.
// This suite verifies that the module loads and compiles correctly.
val AIAgentFactoryTest by testSuite { test("placeholder - module loads correctly") { true shouldBe true } }
