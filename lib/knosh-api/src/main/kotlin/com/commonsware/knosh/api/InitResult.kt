package com.commonsware.knosh.api

import com.commonsware.knosh.agents.ConfigInitException
import com.commonsware.knosh.agents.writeDefaultConfig
import dev.drewhamilton.poko.Poko
import java.nio.file.Path

/**
 * The result of attempting to initialise a Knosh config file.
 *
 * @see initKnoshConfig
 */
public sealed interface InitResult {
  /** The config file was written successfully. */
  @Poko public class Success(public val path: Path) : InitResult

  /** The config file could not be written. */
  @Poko public class Failure(public val message: String) : InitResult
}

/**
 * Writes a JSON file containing all Knosh config defaults to the appropriate location.
 *
 * @param global when `true` writes to the global config location; when `false` writes to the local (project-level)
 *   config location
 * @param configFile overrides the resolved path; used in tests only
 * @return [InitResult.Success] with the written [Path], or [InitResult.Failure] with a human-readable message if the
 *   file already exists or a disk error occurs
 */
public fun initKnoshConfig(global: Boolean, configFile: Path? = null): InitResult =
  try {
    InitResult.Success(writeDefaultConfig(global, configFile))
  } catch (e: ConfigInitException) {
    @Suppress("UnsafeCallOnNullableType") InitResult.Failure(e.message!!)
  }
