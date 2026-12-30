/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common.util

/** Generic utility methods used to validate data.
  *
  * @apiNote
  *   This is not part of the public API of the SCRAM library, it's provided as
  *   a helper utility and could be renamed or removed at any time.
  */
object Preconditions {

  /** Checks that the argument is not null.
    *
    * @param value
    *   The value to be checked
    * @param valueName
    *   The name of the value that is checked in the method
    * @tparam T
    *   The type of the value
    * @return
    *   The same value passed as argument
    * @throws IllegalArgumentException
    *   If value is null.
    */
  def checkNotNull[T](value: T, valueName: String): T = {
    if (null == value) {
      throw new IllegalArgumentException("Null value for '" + valueName + "'")
    }
    value
  }

  /** Java:
    * `assert ref != null : "Misuse of castNonNull: called with a null argument"; return ref;`
    *
    * Java assertions are disabled unless the JVM runs with `-ea`, so in
    * production the original returns `ref` unchanged even when it is `null`
    * (several parsers rely on that, e.g. a short server-first-message reaches
    * `ScramAttributeValue.parse(null)` and yields a `ScramParseException`). The
    * port keeps that production behaviour and does not throw.
    */
  def castNonNull[T](ref: T): T = {
    ref
  }

  /** Checks that the String is not null and not empty.
    *
    * @param value
    *   The String to check
    * @param valueName
    *   The name of the value that is checked in the method
    * @return
    *   The same String passed as argument
    * @throws IllegalArgumentException
    *   If value is null or empty
    */
  def checkNotEmpty(value: String, valueName: String): String = {
    if (checkNotNull(value, valueName).isEmpty()) {
      throw new IllegalArgumentException(
        "The value for '" + valueName + "' must not be empty"
      )
    }
    value
  }

  /** Checks that the char[] is not null and not empty.
    *
    * @param value
    *   The String to check
    * @param valueName
    *   The name of the value that is checked in the method
    * @return
    *   The same String passed as argument
    * @throws IllegalArgumentException
    *   If value is null or empty
    */
  def checkNotEmpty(value: Array[Char], valueName: String): Array[Char] = {
    if (checkNotNull(value, valueName).length == 0) {
      throw new IllegalArgumentException(
        "The value for '" + valueName + "' must not be empty"
      )
    }
    value
  }

  /** Checks that the argument is valid, based in a check boolean condition.
    *
    * @param check
    *   The boolean check
    * @param valueName
    *   The name of the value that is checked in the method
    * @throws IllegalArgumentException
    *   if check is not valid
    */
  def checkArgument(check: Boolean, valueName: String): Unit = {
    if (!check) {
      throw new IllegalArgumentException(
        "Argument '" + valueName + "' is not valid"
      )
    }
  }

  /** Checks that the argument is valid, based in a check boolean condition.
    *
    * @param check
    *   The boolean check
    * @param valueName
    *   The name of the value that is checked in the method
    * @param errMsg
    *   Detail of the error message
    * @throws IllegalArgumentException
    *   if check is not valid
    */
  def checkArgument(check: Boolean, valueName: String, errMsg: String): Unit = {
    if (!check) {
      throw new IllegalArgumentException(
        "Argument '" + valueName + "' is not valid, " + errMsg
      )
    }
  }

  /** Checks that the integer argument is positive.
    *
    * @param value
    *   The value to be checked
    * @param valueName
    *   The name of the value that is checked in the method
    * @return
    *   The same value passed as argument
    * @throws IllegalArgumentException
    *   If value is equal or less than 0
    */
  def gt0(value: Int, valueName: String): Int = {
    if (value <= 0) {
      throw new IllegalArgumentException(
        "'" + valueName + "' must be positive, was: " + value
      )
    }
    value
  }

  /** Returns {@code true} if the given string is null or is the empty string.
    *
    * @param string
    *   a String reference to check
    * @return
    *   {@code true} if the string is null or the string is empty
    */
  def isNullOrEmpty(string: String): Boolean = {
    string == null || string.isEmpty()
  }

}
