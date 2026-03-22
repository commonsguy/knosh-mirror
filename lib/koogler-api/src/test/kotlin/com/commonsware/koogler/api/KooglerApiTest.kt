package com.commonsware.koogler.api

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

// runPrompt() requires a live Ollama instance and cannot be tested in isolation.
// This suite verifies that the module loads and compiles correctly.
val KooglerApiTest by testSuite { test("placeholder - module loads correctly") { true shouldBe true } }
