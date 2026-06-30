package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.Tool

/**
 * Implemented by tools that can be configured with limits from [ToolLimits].
 *
 * This interface allows tools to advertise their own limit application, enabling a uniform
 * [KnoshToolSet.withLimits] implementation that works with any limit-configurable tool without
 * needing a central `when` expression.
 */
public interface LimitConfigurable {
  /**
   * Returns a new instance of this tool with the provided limits applied.
   *
   * @param limits the configurable response-size limits to apply
   * @return a freshly-constructed, limit-configured tool
   */
  public fun withLimits(limits: ToolLimits): Tool<*, *>
}
