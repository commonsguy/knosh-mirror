package com.commonsware.knosh.commands

import dev.drewhamilton.poko.Poko

/**
 * A semantic version per the [Semantic Versioning 2.0.0 specification](https://semver.org/spec/v2.0.0.html).
 *
 * Supported subset: `MAJOR.MINOR.PATCH` with optional `-<prerelease>` and `+<build>` identifiers. Build metadata is
 * parsed but ignored for ordering, as required by the specification (item 10).
 *
 * @property major the non-negative MAJOR version
 * @property minor the non-negative MINOR version
 * @property patch the non-negative PATCH version
 * @property prerelease the pre-release identifier (the part after `-`), or `null` when absent
 * @property build the build metadata (the part after `+`), or `null` when absent
 */
@Poko
public class Semver(
  public val major: Int,
  public val minor: Int,
  public val patch: Int,
  public val prerelease: String? = null,
  public val build: String? = null,
) : Comparable<Semver> {

  /**
   * Returns the canonical semver string representation, e.g. `"1.2.3"`, `"1.0.0-alpha"`, or `"1.0.0+sha.abc"`.
   *
   * @return a `MAJOR.MINOR.PATCH[-prerelease][+build]` string
   */
  override fun toString(): String {
    val prereleasePart = prerelease?.let { "-$it" }.orEmpty()
    val buildPart = build?.let { "+$it" }.orEmpty()

    return "$major.$minor.$patch$prereleasePart$buildPart"
  }

  /** Compares this version to [other] per the Semver 2.0.0 precedence rules (build metadata ignored). */
  override fun compareTo(other: Semver): Int {
    val core = compareValuesBy(this, other, Semver::major, Semver::minor, Semver::patch)

    if (core != 0) return core

    return comparePrerelease(prerelease, other.prerelease)
  }

  /** Companion object holding the [parse] factory. */
  public companion object {
    private val pattern =
      Regex(
        "^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)" +
          "(?:-((?:0|[1-9]\\d*|\\d*[a-zA-Z-][0-9a-zA-Z-]*)(?:\\.(?:0|[1-9]\\d*|\\d*[a-zA-Z-][0-9a-zA-Z-]*))*))?" +
          "(?:\\+([0-9a-zA-Z-]+(?:\\.[0-9a-zA-Z-]+)*))?$"
      )

    /**
     * Parses [text] as a strict Semver 2.0.0 string.
     *
     * @param text the candidate version string
     * @return the parsed [Semver], or `null` when [text] is not a valid strict semver string
     */
    public fun parse(text: String): Semver? {
      val match = pattern.matchEntire(text) ?: return null
      val groups = match.groupValues

      return Semver(
        major = groups[1].toInt(),
        minor = groups[2].toInt(),
        patch = groups[3].toInt(),
        prerelease = groups[4].ifEmpty { null },
        build = groups[5].ifEmpty { null },
      )
    }

    private fun comparePrerelease(a: String?, b: String?): Int =
      when {
        a == null && b == null -> 0
        a == null -> 1
        b == null -> -1
        else -> compareIdentifiers(a.split('.'), b.split('.'))
      }

    private fun compareIdentifiers(a: List<String>, b: List<String>): Int {
      val len = minOf(a.size, b.size)

      for (i in 0 until len) {
        val cmp = compareIdentifier(a[i], b[i])
        if (cmp != 0) return cmp
      }

      return a.size.compareTo(b.size)
    }

    @Suppress("ReturnCount")
    private fun compareIdentifier(a: String, b: String): Int {
      val aInt = a.toIntOrNull()
      val bInt = b.toIntOrNull()

      if (aInt != null && bInt != null) return aInt.compareTo(bInt)
      if (aInt != null) return -1
      if (bInt != null) return 1

      return a.compareTo(b)
    }
  }
}
