/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.util.{ArrayDeque, ArrayList, HashMap, List => JList}

class PGtokenizer(string: String, delim: Char) {

  protected val tokens: JList[String] = new ArrayList[String]()

  tokenize(string, delim)

  def tokenize(string: String, delim: Char): Int = {
    tokens.clear()

    val stack = new ArrayDeque[Character]()
    var p = 0
    var s = 0
    var skipChar = false
    var nestedDoubleQuote = false
    var c: Char = 0

    while (p < string.length()) {
      c = string.charAt(p)

      if (
        c == '(' || c == '[' || c == '<' || (!nestedDoubleQuote && !skipChar && c == '"')
      ) {
        stack.push(c)
        if (c == '"') {
          nestedDoubleQuote = true
          skipChar = true
        }
      }

      if (
        c == ')' || c == ']' || c == '>' || (nestedDoubleQuote && !skipChar && c == '"')
      ) {
        if (c == '"') {
          while (
            !stack.isEmpty() && !Character.valueOf('"').equals(stack.peek())
          ) {
            stack.pop()
          }
          nestedDoubleQuote = false
          stack.pop()
        } else {
          val ch = PGtokenizer.CLOSING_TO_OPENING_CHARACTER.get(c)
          if (!stack.isEmpty() && ch != null && ch.equals(stack.peek())) {
            stack.pop()
          }
        }
      }

      skipChar = c == '\\'

      if (stack.isEmpty() && c == delim) {
        tokens.add(string.substring(s, p))
        s = p + 1
      }

      p += 1
    }

    if (s < string.length()) {
      tokens.add(string.substring(s))
    }

    if (s == string.length() && c == delim) {
      tokens.add("")
    }

    tokens.size()
  }

  def getSize(): Int = tokens.size()

  def getToken(n: Int): String = tokens.get(n)

  def tokenizeToken(n: Int, delim: Char): PGtokenizer =
    new PGtokenizer(getToken(n), delim)

  def remove(l: String, t: String): Unit = {
    var i = 0
    while (i < tokens.size()) {
      tokens.set(i, PGtokenizer.remove(tokens.get(i), l, t))
      i += 1
    }
  }

  def removePara(): Unit = remove("(", ")")

  def removeBox(): Unit = remove("[", "]")

  def removeAngle(): Unit = remove("<", ">")

  def removeCurlyBrace(): Unit = remove("{", "}")
}

object PGtokenizer {

  private val CLOSING_TO_OPENING_CHARACTER: HashMap[Character, Character] = {
    val m = new HashMap[Character, Character]()
    m.put(')', '(')
    m.put(']', '[')
    m.put('>', '<')
    m.put('"', '"')
    m
  }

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

  def removePara(s: String): String = remove(s, "(", ")")

  def removeBox(s: String): String = remove(s, "[", "]")

  def removeAngle(s: String): String = remove(s, "<", ">")

  def removeCurlyBrace(s: String): String = remove(s, "{", "}")
}
