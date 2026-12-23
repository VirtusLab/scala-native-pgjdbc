/*
 * Copyright (c) 2019 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.stringprep

import java.nio.CharBuffer
// Scala Native: our Normalizer, not scala-java-locales' java.text.Normalizer (see its doc)
import org.virtuslab.jdbc.postgres.internal.Normalizer
import java.util.EnumSet
import java.util.Locale
import java.util.Objects
import java.util.Set
import java.util.function.IntPredicate

/** Java implementation of StringPrep (RFC 3454).
  *
  * @see
  *   <a href="https://tools.ietf.org/html/rfc3454">RFC 3454</a>
  * @version 2.0
  */
final class Stringprep private[stringprep] (
    profile0: Profile,
    storedStrings: Boolean
) {

  /* Create a Stringprep instance based on a {@link Profile} {@link Option}s and the two different
   * types of strings in typical protocols where internationalized strings are used: "stored
   * strings" and "queries".
   *
    * @param profile
   *   includes the options to implement a Stringprep profile.
   * @param storedStrings
   *   "stored strings" MUST NOT contain unassigned code points, "queries" MAY include them.
   * @throws NullPointerException
   *   if {@code profile} is {@code null}.
   */
  Objects.requireNonNull(profile0)
  private val options: Set[Option] =
    EnumSet.copyOf(Objects.requireNonNull(profile0.profile()))
  private val mapToNothing: Boolean = options.contains(Option.MAP_TO_NOTHING)
  private val additionalMapping: Boolean =
    options.contains(Option.ADDITIONAL_MAPPING)
  private val caseFoldNfkc: Boolean = options.contains(Option.CASE_FOLD_NFKC)
  private val caseFoldNoNormalization: Boolean =
    options.contains(Option.CASE_FOLD_NO_NORMALIZATION)
  private val normalizeKc: Boolean = options.contains(Option.NORMALIZE_KC)
  private val checkBidi: Boolean = options.contains(Option.CHECK_BIDI)
  private val forbidAdditionalCharacters: Boolean =
    options.contains(Option.FORBID_ADDITIONAL_CHARACTERS)
  private val forbidAsciiSpaces: Boolean =
    options.contains(Option.FORBID_ASCII_SPACES)
  private val forbidNonAsciiSpaces: Boolean =
    options.contains(Option.FORBID_NON_ASCII_SPACES)
  private val forbidAsciiControl: Boolean =
    options.contains(Option.FORBID_ASCII_CONTROL)
  private val forbidNonAsciiControl: Boolean =
    options.contains(Option.FORBID_NON_ASCII_CONTROL)
  private val forbidPrivateUse: Boolean =
    options.contains(Option.FORBID_PRIVATE_USE)
  private val forbidNonCharacter: Boolean =
    options.contains(Option.FORBID_NON_CHARACTER)
  private val forbidSurrogate: Boolean =
    options.contains(Option.FORBID_SURROGATE)
  private val forbidInappropriatePlainText: Boolean =
    options.contains(Option.FORBID_INAPPROPRIATE_FOR_PLAIN_TEXT)
  private val forbidInappropriateCanonRep: Boolean =
    options.contains(Option.FORBID_INAPPROPRIATE_FOR_CANON_REP)
  private val forbidChangeDisplayDeprecated: Boolean =
    options.contains(Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED)
  private val forbidTagging: Boolean = options.contains(Option.FORBID_TAGGING)
  private val forbidUnassigned: Boolean = storedStrings
  private val profile: Profile = profile0

  /** Preparation of Internationalized Strings.
    *
    * <p>The steps for preparing strings are:
    *
    * <ol> <li>Map -- For each character in the input, check if it has a mapping
    * and, if so, replace it with its mapping. This is described in <a
    * href="https://tools.ietf.org/html/rfc3454#section-3">section 3</a>.
    *
    * <li>Normalize -- Possibly normalize the result of step 1 using Unicode
    * normalization. This is described in <a
    * href="https://tools.ietf.org/html/rfc3454#section-4">section 4</a>.
    *
    * <li>Prohibit -- Check for any characters that are not allowed in the
    * output. If any are found, return an error. This is described in <a
    * href="https://tools.ietf.org/html/rfc3454#section-5">section 5</a>.
    *
    * <li>Check bidi -- Possibly check for right-to-left characters, and if any
    * are found, make sure that the whole string satisfies the requirements for
    * bidirectional strings. If the string does not satisfy the requirements for
    * bidirectional strings, return an error. This is described in <a
    * href="https://tools.ietf.org/html/rfc3454#section-6">section 6</a>. </ol>
    *
    * @param string
    *   to prepare.
    *
    * @return
    *   The prepared string following the options of the profile.
    * @throws IllegalArgumentException
    *   if there are prohibited or bidi characters depending on the profile
    *   used.
    * @throws NullPointerException
    *   if {@code string} is {@code null}.
    */
  private[stringprep] def prepare(string: Array[Char]): Array[Char] = {
    Objects.requireNonNull(string, "The string to prepare must not be null")
    if (string.length == 0) {
      string
    } else {
      var value: Array[Char] = string.clone()

      // 1) Map -- For each character in the input, check if it has a mapping
      // and, if so, replace it with its mapping.
      value = map(value)

      // 2) Normalize -- Possibly normalize the result of step 1 using Unicode
      // normalization.
      if (normalizeKc) {
        value = Normalizer
          .normalize(CharBuffer.wrap(value), Normalizer.Form.NFKC)
          .toCharArray()
      }

      val firstRandAlCat =
        Tables.bidirectionalPropertyRorAL(Character.codePointAt(value, 0))
      val lastRandAlCat =
        Tables.bidirectionalPropertyRorAL(
          Character.codePointAt(value, value.length - 1)
        )
      var containsRandAlCat = false
      var containsLcat = false
      var codePoint = 0
      var i = 0
      while (i < value.length) {
        codePoint = Character.codePointAt(value, i)

        // 3) Prohibit -- Check for any characters that are not allowed in the
        // output. If any are found, return an error.
        prohibitedOutput(codePoint)

        // 4) Check bidi -- Possibly check for right-to-left characters, and if
        // any are found, make sure that the whole string satisfies the
        // requirements for bidirectional strings. If the string does not
        // satisfy the requirements for bidirectional strings, return an
        // error.
        if (checkBidi) {
          // 1) The characters in section 5.8 MUST be prohibited.
          Stringprep.checkProhibited(
            true,
            Tables.prohibitionChangeDisplayProperties(_),
            codePoint,
            "Prohibited control character"
          )

          if (Tables.bidirectionalPropertyRorAL(codePoint)) {
            containsRandAlCat = true
          }
          if (Tables.bidirectionalPropertyL(codePoint)) {
            containsLcat = true
          }
          // 2) If a string contains any RandALCat character,
          // the string MUST NOT contain any LCat character.
          if (containsRandAlCat && containsLcat) {
            throw new IllegalArgumentException(
              "Prohibited string with RandALCat and LCat"
            )
          }
          // 3) If a string contains any RandALCat character, a RandALCat
          // character MUST be the first character of the string, and a
          // RandALCat character MUST be the last character of the string.
          if (containsRandAlCat && !(firstRandAlCat && lastRandAlCat)) {
            throw new IllegalArgumentException(
              "RandALCat character is not the first and the last character"
            )
          }
        }
        i += Character.charCount(codePoint)
      }

      value
    }
  }

  private def map(string: Array[Char]): Array[Char] = {
    val mapping = new java.lang.StringBuilder(string.length)
    var codePoint = 0
    var i = 0
    while (i < string.length) {
      codePoint = Character.codePointAt(string, i)

      if (mapToNothing && Tables.mapToNothing(codePoint)) { // NOPMD
        // The following characters are simply deleted from the input (that is,
        // they are mapped to nothing) because their presence or absence in
        // protocol identifiers should not make two strings different. They are
        // listed in Table B.1.
      } else if (normalizeKc && caseFoldNfkc) {
        // appendix B.2 is for profiles that also use Unicode
        // normalization form KC
        for (cp <- Tables.mapWithNfkc(codePoint)) {
          mapping.appendCodePoint(cp)
        }
      } else if (!normalizeKc && caseFoldNoNormalization) {
        // while appendix B.3 is for profiles that do
        // not use Unicode normalization
        for (cp <- Tables.mapWithoutNormalization(codePoint)) {
          mapping.appendCodePoint(cp)
        }
      } else if (additionalMapping) {
        // - Any additional mapping tables specific to the profile
        for (cp <- profile.additionalMappingTable(codePoint)) {
          mapping.appendCodePoint(cp)
        }
      } else {
        mapping.appendCodePoint(codePoint)
      }
      i += Character.charCount(codePoint)
    }

    val arr = new Array[Char](mapping.length())
    mapping.getChars(0, mapping.length(), arr, 0)
    arr
  }

  private def prohibitedOutput(codePoint: Int): Unit = {
    // - Any additional characters that are prohibited as output specific to
    // the profile
    Stringprep.checkProhibited(
      forbidAdditionalCharacters,
      profile.prohibitedAdditionalCharacters(_),
      codePoint,
      "Prohibited code point"
    )

    Stringprep.checkProhibited(
      forbidAsciiSpaces,
      Tables.prohibitionAsciiSpace(_),
      codePoint,
      "Prohibited ASCII space"
    )
    Stringprep.checkProhibited(
      forbidNonAsciiSpaces,
      Tables.prohibitionNonAsciiSpace(_),
      codePoint,
      "Prohibited non-ASCII space"
    )
    Stringprep.checkProhibited(
      forbidAsciiControl,
      Tables.prohibitionAsciiControl(_),
      codePoint,
      "Prohibited ASCII control"
    )
    Stringprep.checkProhibited(
      forbidNonAsciiControl,
      Tables.prohibitionNonAsciiControl(_),
      codePoint,
      "Prohibited non-ASCII control"
    )
    Stringprep.checkProhibited(
      forbidPrivateUse,
      Tables.prohibitionPrivateUse(_),
      codePoint,
      "Prohibited private use character"
    )
    Stringprep.checkProhibited(
      forbidNonCharacter,
      Tables.prohibitionNonCharacterCodePoints(_),
      codePoint,
      "Prohibited non-character code point"
    )
    Stringprep.checkProhibited(
      forbidSurrogate,
      Tables.prohibitionSurrogateCodes(_),
      codePoint,
      "Prohibited surrogate code point"
    )
    Stringprep.checkProhibited(
      forbidInappropriatePlainText,
      Tables.prohibitionInappropriatePlainText(_),
      codePoint,
      "Prohibited plain text code point"
    )
    Stringprep.checkProhibited(
      forbidInappropriateCanonRep,
      Tables.prohibitionInappropriateCanonicalRepresentation(_),
      codePoint,
      "Prohibited non-canonical code point"
    )
    Stringprep.checkProhibited(
      forbidChangeDisplayDeprecated,
      Tables.prohibitionChangeDisplayProperties(_),
      codePoint,
      "Prohibited control character"
    )
    Stringprep.checkProhibited(
      forbidTagging,
      Tables.prohibitionTaggingCharacters(_),
      codePoint,
      "Prohibited tagging character"
    )

    // All code points not assigned in the character repertoire named in a
    // stringprep profile are called "unassigned code points". Stored
    // strings using the profile MUST NOT contain any unassigned code
    // points. Queries for matching strings MAY contain unassigned code
    // points.
    Stringprep.checkProhibited(
      forbidUnassigned,
      Tables.unassignedCodePoints(_),
      codePoint,
      "Unassigned code point"
    )
  }

}

object Stringprep {

  /** Lookup the provider service that contains the profile.
    *
    * @param profileName
    *   name of the profile to lookup from the ServiceLoader.
    * @return
    *   Profile if there is a provider match.
    * @throws IllegalArgumentException
    *   if no provider is found.
    * @throws NullPointerException
    *   if {@code profileName} is {@code null}.
    */
  def getProvider(profileName: String): Profile = {
    Objects.requireNonNull(profileName, "The profile name must not be null")
    val profile = StringprepLocator.getProfile(profileName)
    if (profile == null) {
      throw new IllegalArgumentException(
        "No provider found for: " + profileName
      )
    }
    profile
  }

  private def checkProhibited(
      forbid: Boolean,
      tableCheck: IntPredicate,
      codePoint: Int,
      msg: String
  ): Unit = {
    if (forbid && tableCheck.test(codePoint)) {
      throw new IllegalArgumentException(
        String.format(
          Locale.ROOT,
          "%s \"0x%04X\"",
          msg,
          Integer.valueOf(codePoint)
        )
      )
    }
  }

}
