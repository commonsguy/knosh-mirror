package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val StatusFeatureTest by testSuite {
  test("onStarting forwards Starting status") {
    val captured = mutableListOf<AgentStatus>()
    val feature = StatusFeature { captured += it }

    feature.onStarting()

    captured shouldBe listOf(AgentStatus.Starting)
  }

  test("onCallingModel forwards CallingModel status") {
    val captured = mutableListOf<AgentStatus>()
    val feature = StatusFeature { captured += it }

    feature.onCallingModel()

    captured shouldBe listOf(AgentStatus.CallingModel)
  }

  test("onRunningTool forwards RunningTool status carrying the tool name") {
    val captured = mutableListOf<AgentStatus>()
    val feature = StatusFeature { captured += it }

    feature.onRunningTool("grep")

    captured shouldBe listOf(AgentStatus.RunningTool("grep"))
  }
}
