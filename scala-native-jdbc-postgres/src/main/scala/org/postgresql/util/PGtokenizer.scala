/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.util.{ArrayDeque, ArrayList, Deque, HashMap, List => JList, Map => JMap}

/**
 * This class is used to tokenize the text output of org.postgres. It's mainly used by the geometric
 * classes, but is useful in parsing any output from custom data types output from org.postgresql.
 *
 * @see org.postgresql.geometric.PGbox
 * @see org.postgresql.geometric.PGcircle
 * @see org.postgresql.geometric.PGlseg
 * @see org.postgresql.geometric.PGpath
 * @see org.postgresql.geometric.PGpoint
 * @see org.postgresql.geometric.PGpolygon
 *
 * Constructor: Create a tokeniser.
 *
 * <p>We could have used StringTokenizer to do this, however, we needed to handle nesting of '(' ')'
 * '[' ']' '&lt;' and '&gt;' as these are used by the geometric data types.</p>
 *
 * @param string containing tokens
 * @param delim single character to split the tokens
 */
class PGtokenizer(string: String, delim: Char) {

  // Our tokens
  protected[util] var tokens: JList[String] = new ArrayList[String]()

  tokenize(string, delim)

  /**
   * This resets this tokenizer with a new string and/or delimiter.
   *
   * @param string containing tokens
   * @param delim single character to split the tokens
   * @return number of tokens
   */
  def tokenize(string: String, delim: Char): Int = {
    tokens.clear()

    val stack: Deque[Character] = new ArrayDeque[Character]()

    // stack keeps track of the levels we are in the current token.
    // if stack.size is > 0 then we don't split a token when delim is matched.
    //
    // The Geometric datatypes use this, because often a type may have others
    // (usually PGpoint) embedded within a token.
    //
    // Peter 1998 Jan 6 - Added < and > to the nesting rules
    var p = 0
    var s = 0
    var skipChar = false
    var nestedDoubleQuote = false
    var c: Char = 0.toChar
    while (p < string.length()) {
      c = string.charAt(p)

      // increase nesting if an open character is found
      if (c == '(' || c == '[' || c == '<' || (!nestedDoubleQuote && !skipChar && c == '"')) {
        stack.push(c)
        if (c == '"') {
          nestedDoubleQuote = true
          skipChar = true
        }
      }

      // decrease nesting if a close character is found
      if (c == ')' || c == ']' || c == '>' || (nestedDoubleQuote && !skipChar && c == '"')) {

        if (c == '"') {
          while (!stack.isEmpty() && !Character.valueOf('"').equals(stack.peek())) {
            stack.pop()
          }
          nestedDoubleQuote = false
          stack.pop()
        } else {
          val ch: Character | Null = PGtokenizer.CLOSING_TO_OPENING_CHARACTER.get(c)
          if (!stack.isEmpty() && ch != null && ch.equals(stack.peek())) {
            stack.pop()
          }
        }
      }

      skipChar = c == '\\'

      if (stack.isEmpty() && c == delim) {
        tokens.add(string.substring(s, p))
        s = p + 1 // +1 to skip the delimiter
      }

      p += 1
    }

    // Don't forget the last token ;-)
    if (s < string.length()) {
      tokens.add(string.substring(s))
    }

    // check for last token empty
    if (s == string.length() && c == delim) {
      tokens.add("")
    }

    tokens.size()
  }

  /**
   * @return the number of tokens available
   */
  def getSize(): Int = tokens.size()

  /**
   * @param n Token number ( 0 ... getSize()-1 )
   * @return The token value
   */
  def getToken(n: Int): String = tokens.get(n)

  /**
   * This returns a new tokenizer based on one of our tokens.
   *
   * <p>The geometric datatypes use this to process nested tokens (usually PGpoint).</p>
   *
   * @param n Token number ( 0 ... getSize()-1 )
   * @param delim The delimiter to use
   * @return A new instance of PGtokenizer based on the token
   */
  def tokenizeToken(n: Int, delim: Char): PGtokenizer =
    new PGtokenizer(getToken(n), delim)

  /**
   * This removes the lead/trailing strings from all tokens.
   *
   * @param l Leading string to remove
   * @param t Trailing string to remove
   */
  def remove(l: String, t: String): Unit = {
    var i = 0
    while (i < tokens.size()) {
      tokens.set(i, PGtokenizer.remove(tokens.get(i), l, t))
      i += 1
    }
  }

  /**
   * Removes ( and ) from the beginning and end of all tokens.
   */
  def removePara(): Unit = remove("(", ")")

  /**
   * Removes [ and ] from the beginning and end of all tokens.
   */
  def removeBox(): Unit = remove("[", "]")

  /**
   * Removes &lt; and &gt; from the beginning and end of all tokens.
   */
  def removeAngle(): Unit = remove("<", ">")

  /**
   * Removes &lt; and &gt; from the beginning and end of all tokens.
   */
  def removeCurlyBrace(): Unit = remove("{", "}")
}

object PGtokenizer {

  private val CLOSING_TO_OPENING_CHARACTER: JMap[Character, Character] = {
    val m = new HashMap[Character, Character]()
    m.put(')', '(')

    m.put(']', '[')

    m.put('>', '<')

    m.put('"', '"')
    m
  }

  /**
   * This removes the lead/trailing strings from a string.
   *
   * @param s Source string
   * @param l Leading string to remove
   * @param t Trailing string to remove
   * @return String without the lead/trailing strings
   */
  def remove(s: String, l: String, t: String): String = {
    var result = s
    if (result.startsWith(l)) {
      result = result.substring(l.length())
    }
    if (result.endsWith(t)) {
      result = result.substring(0, result.length() - t.length())
    }
    result
  }

  /**
   * Removes ( and ) from the beginning and end of a string.
   *
   * @param s String to remove from
   * @return String without the ( or )
   */
  def removePara(s: String): String = remove(s, "(", ")")

  /**
   * Removes [ and ] from the beginning and end of a string.
   *
   * @param s String to remove from
   * @return String without the [ or ]
   */
  def removeBox(s: String): String = remove(s, "[", "]")

  /**
   * Removes &lt; and &gt; from the beginning and end of a string.
   *
   * @param s String to remove from
   * @return String without the &lt; or &gt;
   */
  def removeAngle(s: String): String = remove(s, "<", ">")

  /**
   * Removes curly braces { and } from the beginning and end of a string.
   *
   * @param s String to remove from
   * @return String without the { or }
   */
  def removeCurlyBrace(s: String): String = remove(s, "{", "}")
}
