/*
 * Copyright (c) 2006, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.jdbc.{EscapeSyntaxCallMode, EscapedFunctions2}
import org.postgresql.util.{GT, IntList, PSQLException, PSQLState}

import java.sql.SQLException
import java.util.{ArrayList, Collections, List as JList}

object Parser {
  @throws[SQLException]
  def parseJdbcSql(
      query: String,
      standardConformingStrings: Boolean,
      withParameters: Boolean,
      splitStatements: Boolean,
      isBatchedReWriteConfigured: Boolean,
      quoteReturningIdentifiers: Boolean,
      returningColumnNames: String*
  ): JList[NativeQuery] = {

    if (
      !withParameters && !splitStatements
      && returningColumnNames != null && returningColumnNames.isEmpty
    ) {
      return Collections.singletonList(
        new NativeQuery(
          query,
          SqlCommand.createStatementTypeInfo(SqlCommandType.BLANK)
        )
      )
    }

    var fragmentStart = 0
    var inParen = 0

    val aChars = query.toCharArray()

    val nativeSql = new StringBuilder(query.length + 10)
    var bindPositions: IntList | Null = null
    var nativeQueries: ArrayList[NativeQuery] | Null = null
    var isCurrentReWriteCompatible = false
    var isValuesFound = false
    var valuesParenthesisOpenPosition = -1
    var valuesParenthesisClosePosition = -1
    var valuesParenthesisCloseFound = false
    var isInsertPresent = false
    var isReturningPresent = false
    var isReturningPresentPrev = false
    var isBeginPresent = false
    var isBeginAtomicPresent = false
    var currentCommandType = SqlCommandType.BLANK
    var prevCommandType = SqlCommandType.BLANK
    var numberOfStatements = 0

    var whitespaceOnly = true
    var keyWordCount = 0
    var keywordStart = -1
    var keywordEnd = -1

    var i = 0
    while (i < aChars.length) {
      val aChar = aChars(i)
      var isKeyWordChar = false
      whitespaceOnly &= aChar == ';' || Character.isWhitespace(aChar)
      keywordEnd = i

      aChar match {
        case '\'' =>
          i = Parser.parseSingleQuotes(aChars, i, standardConformingStrings)

        case '"' =>
          i = Parser.parseDoubleQuotes(aChars, i)

        case '-' =>
          i = Parser.parseLineComment(aChars, i)

        case '/' =>
          i = Parser.parseBlockComment(aChars, i)

        case '$' =>
          i = Parser.parseDollarQuotes(aChars, i)

        case ')' =>
          inParen -= 1
          if (inParen == 0 && isValuesFound && !valuesParenthesisCloseFound) {
            valuesParenthesisClosePosition =
              nativeSql.length + i - fragmentStart
          }

        case '?' =>
          nativeSql.appendAll(aChars, fragmentStart, i - fragmentStart)
          if (i + 1 < aChars.length && aChars(i + 1) == '?') {
            nativeSql.append('?')
            i += 1
          } else {
            if (!withParameters) {
              nativeSql.append('?')
            } else {
              if (bindPositions == null) {
                bindPositions = new IntList()
              }
              bindPositions.nn.add(nativeSql.length)
              val bindIndex = bindPositions.nn.size()
              nativeSql.append(NativeQuery.bindName(bindIndex))
            }
          }
          fragmentStart = i + 1

        case ';' =>
          if (!isBeginAtomicPresent && inParen == 0) {
            if (!whitespaceOnly) {
              numberOfStatements += 1
              nativeSql.appendAll(aChars, fragmentStart, i - fragmentStart)
              whitespaceOnly = true
            }
            fragmentStart = i + 1
            if (nativeSql.length > 0) {
              if (
                addReturning(
                  nativeSql,
                  currentCommandType,
                  returningColumnNames.toArray,
                  isReturningPresent,
                  quoteReturningIdentifiers
                )
              ) {
                isReturningPresent = true
              }

              if (splitStatements) {
                if (nativeQueries == null) {
                  nativeQueries = new ArrayList[NativeQuery]()
                }

                if (
                  !isValuesFound || !isCurrentReWriteCompatible || valuesParenthesisClosePosition == -1
                  || (bindPositions != null
                    && valuesParenthesisClosePosition < bindPositions.nn.get(
                      bindPositions.nn.size() - 1
                    ))
                ) {
                  valuesParenthesisOpenPosition = -1
                  valuesParenthesisClosePosition = -1
                }

                nativeQueries.nn.add(
                  new NativeQuery(
                    nativeSql.toString(),
                    toIntArray(bindPositions),
                    false,
                    SqlCommand.createStatementTypeInfo(
                      currentCommandType,
                      isBatchedReWriteConfigured,
                      valuesParenthesisOpenPosition,
                      valuesParenthesisClosePosition,
                      isReturningPresent,
                      nativeQueries.nn.size()
                    )
                  )
                )
              }
            }
            prevCommandType = currentCommandType
            isReturningPresentPrev = isReturningPresent
            currentCommandType = SqlCommandType.BLANK
            isReturningPresent = false
            if (splitStatements) {
              if (bindPositions != null) {
                bindPositions.nn.clear()
              }
              nativeSql.setLength(0)
              isValuesFound = false
              isCurrentReWriteCompatible = false
              valuesParenthesisOpenPosition = -1
              valuesParenthesisClosePosition = -1
              valuesParenthesisCloseFound = false
            }
          }

        case _ =>
          if (keywordStart >= 0) {
            isKeyWordChar = isIdentifierContChar(aChar)
          } else {
            isKeyWordChar = isIdentifierStartChar(aChar)
            if (isKeyWordChar) {
              keywordStart = i
              if (valuesParenthesisOpenPosition != -1 && inParen == 0) {
                valuesParenthesisCloseFound = true
              }
            }
          }
      }

      if (keywordStart >= 0 && (i == aChars.length - 1 || !isKeyWordChar)) {
        val wordLength =
          (if (isKeyWordChar) i + 1 else keywordEnd) - keywordStart
        if (currentCommandType == SqlCommandType.BLANK) {
          if (wordLength == 6 && parseCreateKeyword(aChars, keywordStart))
            currentCommandType = SqlCommandType.CREATE
          else if (wordLength == 5 && parseAlterKeyword(aChars, keywordStart))
            currentCommandType = SqlCommandType.ALTER
          else if (wordLength == 6 && parseUpdateKeyword(aChars, keywordStart))
            currentCommandType = SqlCommandType.UPDATE
          else if (wordLength == 6 && parseDeleteKeyword(aChars, keywordStart))
            currentCommandType = SqlCommandType.DELETE
          else if (wordLength == 4 && parseMoveKeyword(aChars, keywordStart))
            currentCommandType = SqlCommandType.MOVE
          else if (wordLength == 6 && parseSelectKeyword(aChars, keywordStart))
            currentCommandType = SqlCommandType.SELECT
          else if (wordLength == 4 && parseWithKeyword(aChars, keywordStart))
            currentCommandType = SqlCommandType.WITH
          else if (
            wordLength == 6 && parseInsertKeyword(aChars, keywordStart)
          ) {
            if (
              !isInsertPresent && (nativeQueries == null || nativeQueries.nn
                .isEmpty())
            ) {
              isCurrentReWriteCompatible = keyWordCount == 0
              isInsertPresent = true
              currentCommandType = SqlCommandType.INSERT
            } else {
              isCurrentReWriteCompatible = false
            }
          }
        } else if (currentCommandType == SqlCommandType.WITH && inParen == 0) {
          val command =
            parseWithCommandType(aChars, i, keywordStart, wordLength)
          if (command != null) {
            currentCommandType = command
          }
        } else if (currentCommandType == SqlCommandType.CREATE) {
          if (wordLength == 5 && parseBeginKeyword(aChars, keywordStart)) {
            isBeginPresent = true
          } else {
            if (isBeginPresent) {
              if (wordLength == 6 && parseAtomicKeyword(aChars, keywordStart)) {
                isBeginAtomicPresent = true
              }
              isBeginPresent = false
            }
          }
        }
        if (inParen != 0 || aChar == ')') {
          // RETURNING and VALUES cannot be present in parentheses
        } else if (
          wordLength == 9 && parseReturningKeyword(aChars, keywordStart)
        ) {
          isReturningPresent = true
        } else if (
          wordLength == 6 && parseValuesKeyword(aChars, keywordStart)
        ) {
          isValuesFound = true
        }
        keywordStart = -1
        keyWordCount += 1
      }
      if (aChar == '(') {
        inParen += 1
        if (
          inParen == 1 && isValuesFound && valuesParenthesisOpenPosition == -1
        ) {
          valuesParenthesisOpenPosition = nativeSql.length + i - fragmentStart
        }
      }
      i += 1
    }

    if (
      !isValuesFound || !isCurrentReWriteCompatible || valuesParenthesisClosePosition == -1
      || (bindPositions != null
        && valuesParenthesisClosePosition < bindPositions.nn.get(
          bindPositions.nn.size() - 1
        ))
    ) {
      valuesParenthesisOpenPosition = -1
      valuesParenthesisClosePosition = -1
    }

    if (fragmentStart < aChars.length && !whitespaceOnly) {
      nativeSql.appendAll(aChars, fragmentStart, aChars.length - fragmentStart)
    } else {
      if (numberOfStatements > 1) {
        isReturningPresent = false
        currentCommandType = SqlCommandType.BLANK
      } else if (numberOfStatements == 1) {
        isReturningPresent = isReturningPresentPrev
        currentCommandType = prevCommandType
      }
    }

    if (nativeSql.length == 0) {
      return if (nativeQueries != null) nativeQueries.nn
      else Collections.emptyList()
    }

    if (
      addReturning(
        nativeSql,
        currentCommandType,
        returningColumnNames.toArray,
        isReturningPresent,
        quoteReturningIdentifiers
      )
    ) {
      isReturningPresent = true
    }

    val lastQuery = new NativeQuery(
      nativeSql.toString(),
      toIntArray(bindPositions),
      !splitStatements,
      SqlCommand.createStatementTypeInfo(
        currentCommandType,
        isBatchedReWriteConfigured,
        valuesParenthesisOpenPosition,
        valuesParenthesisClosePosition,
        isReturningPresent,
        if (nativeQueries == null) 0 else nativeQueries.nn.size()
      )
    )

    if (nativeQueries == null) {
      return Collections.singletonList(lastQuery)
    }

    if (!whitespaceOnly) {
      nativeQueries.nn.add(lastQuery)
    }
    nativeQueries.nn
  }

  private def parseWithCommandType(
      aChars: Array[Char],
      i: Int,
      keywordStart: Int,
      wordLength: Int
  ): SqlCommandType | Null = {
    val command: SqlCommandType =
      if (wordLength == 6 && parseUpdateKeyword(aChars, keywordStart))
        SqlCommandType.UPDATE
      else if (wordLength == 6 && parseDeleteKeyword(aChars, keywordStart))
        SqlCommandType.DELETE
      else if (wordLength == 6 && parseInsertKeyword(aChars, keywordStart))
        SqlCommandType.INSERT
      else if (wordLength == 6 && parseSelectKeyword(aChars, keywordStart))
        SqlCommandType.SELECT
      else return null

    var nextInd = i
    while (nextInd < aChars.length) {
      val nextChar = aChars(nextInd)
      if (nextChar == '-') {
        nextInd = Parser.parseLineComment(aChars, nextInd)
      } else if (nextChar == '/') {
        nextInd = Parser.parseBlockComment(aChars, nextInd)
      } else if (!Character.isWhitespace(nextChar)) {
        // found non-whitespace
        if (
          nextInd + 2 >= aChars.length
          || !parseAsKeyword(aChars, nextInd)
          || isIdentifierContChar(aChars(nextInd + 2))
        ) {
          return command
        }
        return null
      }
      nextInd += 1
    }
    // reached end - no AS found
    command
  }

  @throws[SQLException]
  private def addReturning(
      nativeSql: StringBuilder,
      currentCommandType: SqlCommandType,
      returningColumnNames: Array[String],
      isReturningPresent: Boolean,
      quoteReturningIdentifiers: Boolean
  ): Boolean = {
    if (isReturningPresent || returningColumnNames.length == 0) return false
    if (
      currentCommandType != SqlCommandType.INSERT
      && currentCommandType != SqlCommandType.UPDATE
      && currentCommandType != SqlCommandType.DELETE
      && currentCommandType != SqlCommandType.WITH
    ) return false

    nativeSql.append("\nRETURNING ")
    if (
      returningColumnNames.length == 1 && returningColumnNames(0).charAt(
        0
      ) == '*'
    ) {
      nativeSql.append('*')
      return true
    }
    var col = 0
    while (col < returningColumnNames.length) {
      val columnName = returningColumnNames(col)
      if (col > 0) nativeSql.append(", ")
      if (quoteReturningIdentifiers) {
        Utils.escapeIdentifier(nativeSql, columnName)
      } else {
        nativeSql.append(columnName)
      }
      col += 1
    }
    true
  }

  private def toIntArray(list: IntList | Null): Array[Int] | Null = {
    if (list == null) null
    else list.toArray()
  }

  def parseSingleQuotes(
      query: Array[Char],
      offset: Int,
      standardConformingStrings: Boolean
  ): Int = {
    var scs = standardConformingStrings
    if (
      scs && offset >= 2
      && (query(offset - 1) == 'e' || query(offset - 1) == 'E')
      && charTerminatesIdentifier(query(offset - 2))
    ) {
      scs = false
    }

    var pos = offset
    if (scs) {
      pos += 1
      while (pos < query.length) {
        if (query(pos) == '\'') return pos
        pos += 1
      }
    } else {
      pos += 1
      while (pos < query.length) {
        query(pos) match {
          case '\\' => pos += 1
          case '\'' => return pos
          case _    =>
        }
        pos += 1
      }
    }
    query.length
  }

  def parseDoubleQuotes(query: Array[Char], offset: Int): Int = {
    var pos = offset + 1
    while (pos < query.length && query(pos) != '"') {
      pos += 1
    }
    pos
  }

  def parseDollarQuotes(query: Array[Char], offset: Int): Int = {
    var result = offset
    if (
      offset + 1 < query.length
      && (offset == 0 || !isIdentifierContChar(query(offset - 1)))
    ) {
      var endIdx = -1
      if (query(offset + 1) == '$') {
        endIdx = offset + 1
      } else if (isDollarQuoteStartChar(query(offset + 1))) {
        var d = offset + 2
        while (d < query.length) {
          if (query(d) == '$') {
            endIdx = d
            d = query.length // break
          } else if (!isDollarQuoteContChar(query(d))) {
            d = query.length // break
          } else {
            d += 1
          }
        }
      }
      if (endIdx > 0) {
        val tagIdx = offset
        val tagLen = endIdx - offset + 1
        result = endIdx
        result += 1
        while (result < query.length) {
          if (
            query(result) == '$'
            && subArraysEqual(query, tagIdx, result, tagLen)
          ) {
            result += tagLen - 1
            return result
          }
          result += 1
        }
      }
    }
    result
  }

  def parseLineComment(query: Array[Char], offset: Int): Int = {
    var pos = offset
    if (offset + 1 < query.length && query(offset + 1) == '-') {
      while (pos + 1 < query.length) {
        pos += 1
        if (query(pos) == '\r' || query(pos) == '\n') return pos
      }
    }
    pos
  }

  def parseBlockComment(query: Array[Char], offset: Int): Int = {
    var pos = offset
    if (offset + 1 < query.length && query(offset + 1) == '*') {
      var level = 1
      pos += 2
      while (pos < query.length) {
        query(pos - 1) match {
          case '*' =>
            if (query(pos) == '/') {
              level -= 1
              pos += 1
            }
          case '/' =>
            if (query(pos) == '*') {
              level += 1
              pos += 1
            }
          case _ =>
        }
        if (level == 0) {
          pos -= 1
          return pos
        }
        pos += 1
      }
    }
    pos
  }

  def parseDeleteKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) return false
    (query(offset) | 32) == 'd' &&
    (query(offset + 1) | 32) == 'e' &&
    (query(offset + 2) | 32) == 'l' &&
    (query(offset + 3) | 32) == 'e' &&
    (query(offset + 4) | 32) == 't' &&
    (query(offset + 5) | 32) == 'e'
  }

  def parseInsertKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 7)) return false
    (query(offset) | 32) == 'i' &&
    (query(offset + 1) | 32) == 'n' &&
    (query(offset + 2) | 32) == 's' &&
    (query(offset + 3) | 32) == 'e' &&
    (query(offset + 4) | 32) == 'r' &&
    (query(offset + 5) | 32) == 't'
  }

  def parseBeginKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) return false
    (query(offset) | 32) == 'b' &&
    (query(offset + 1) | 32) == 'e' &&
    (query(offset + 2) | 32) == 'g' &&
    (query(offset + 3) | 32) == 'i' &&
    (query(offset + 4) | 32) == 'n'
  }

  def parseAtomicKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 7)) return false
    (query(offset) | 32) == 'a' &&
    (query(offset + 1) | 32) == 't' &&
    (query(offset + 2) | 32) == 'o' &&
    (query(offset + 3) | 32) == 'm' &&
    (query(offset + 4) | 32) == 'i' &&
    (query(offset + 5) | 32) == 'c'
  }

  def parseMoveKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 4)) return false
    (query(offset) | 32) == 'm' &&
    (query(offset + 1) | 32) == 'o' &&
    (query(offset + 2) | 32) == 'v' &&
    (query(offset + 3) | 32) == 'e'
  }

  def parseReturningKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 9)) return false
    (query(offset) | 32) == 'r' &&
    (query(offset + 1) | 32) == 'e' &&
    (query(offset + 2) | 32) == 't' &&
    (query(offset + 3) | 32) == 'u' &&
    (query(offset + 4) | 32) == 'r' &&
    (query(offset + 5) | 32) == 'n' &&
    (query(offset + 6) | 32) == 'i' &&
    (query(offset + 7) | 32) == 'n' &&
    (query(offset + 8) | 32) == 'g'
  }

  def parseSelectKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) return false
    (query(offset) | 32) == 's' &&
    (query(offset + 1) | 32) == 'e' &&
    (query(offset + 2) | 32) == 'l' &&
    (query(offset + 3) | 32) == 'e' &&
    (query(offset + 4) | 32) == 'c' &&
    (query(offset + 5) | 32) == 't'
  }

  def parseAlterKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 5)) return false
    (query(offset) | 32) == 'a' &&
    (query(offset + 1) | 32) == 'l' &&
    (query(offset + 2) | 32) == 't' &&
    (query(offset + 3) | 32) == 'e' &&
    (query(offset + 4) | 32) == 'r'
  }

  def parseCreateKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) return false
    (query(offset) | 32) == 'c' &&
    (query(offset + 1) | 32) == 'r' &&
    (query(offset + 2) | 32) == 'e' &&
    (query(offset + 3) | 32) == 'a' &&
    (query(offset + 4) | 32) == 't' &&
    (query(offset + 5) | 32) == 'e'
  }

  def parseUpdateKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) return false
    (query(offset) | 32) == 'u' &&
    (query(offset + 1) | 32) == 'p' &&
    (query(offset + 2) | 32) == 'd' &&
    (query(offset + 3) | 32) == 'a' &&
    (query(offset + 4) | 32) == 't' &&
    (query(offset + 5) | 32) == 'e'
  }

  def parseValuesKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) return false
    (query(offset) | 32) == 'v' &&
    (query(offset + 1) | 32) == 'a' &&
    (query(offset + 2) | 32) == 'l' &&
    (query(offset + 3) | 32) == 'u' &&
    (query(offset + 4) | 32) == 'e' &&
    (query(offset + 5) | 32) == 's'
  }

  def parseLong(s: String, beginIndex: Int, endIndex: Int): Long = {
    if (endIndex - beginIndex > 16) {
      return java.lang.Long.parseLong(s.substring(beginIndex, endIndex))
    }
    var res: Long = digitAt(s, beginIndex)
    var idx = beginIndex + 1
    while (idx < endIndex) {
      res = res * 10 + digitAt(s, idx)
      idx += 1
    }
    res
  }

  def parseWithKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 4)) return false
    (query(offset) | 32) == 'w' &&
    (query(offset + 1) | 32) == 'i' &&
    (query(offset + 2) | 32) == 't' &&
    (query(offset + 3) | 32) == 'h'
  }

  def parseAsKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 2)) return false
    (query(offset) | 32) == 'a' &&
    (query(offset + 1) | 32) == 's'
  }

  def isDigitAt(s: String, pos: Int): Boolean =
    pos > 0 && pos < s.length() && Character.isDigit(s.charAt(pos))

  def digitAt(s: String, pos: Int): Int = {
    val c = s.charAt(pos) - '0'
    if (c < 0 || c > 9) {
      throw new NumberFormatException(s"Input string: \"$s\", position: $pos")
    }
    c
  }

  def isSpace(c: Char): Boolean =
    c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f'

  def isArrayWhiteSpace(c: Char): Boolean =
    c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == 0x0b

  def isOperatorChar(c: Char): Boolean =
    ",()[].;:+-*/%^<>=~!@#&|`?".indexOf(c) != -1

  def isIdentifierStartChar(c: Char): Boolean =
    Character.isJavaIdentifierStart(c)

  def isIdentifierContChar(c: Char): Boolean =
    Character.isJavaIdentifierPart(c)

  def charTerminatesIdentifier(c: Char): Boolean =
    c == '"' || isSpace(c) || isOperatorChar(c)

  def isDollarQuoteStartChar(c: Char): Boolean =
    c != '$' && isIdentifierStartChar(c)

  def isDollarQuoteContChar(c: Char): Boolean =
    c != '$' && isIdentifierContChar(c)

  private def subArraysEqual(
      arr: Array[Char],
      offA: Int,
      offB: Int,
      len: Int
  ): Boolean = {
    if (
      offA < 0 || offB < 0
      || offA >= arr.length || offB >= arr.length
      || offA + len > arr.length || offB + len > arr.length
    ) return false
    var i = 0
    while (i < len) {
      if (arr(offA + i) != arr(offB + i)) return false
      i += 1
    }
    true
  }

  @throws[SQLException]
  def modifyJdbcCall(
      jdbcSql: String,
      stdStrings: Boolean,
      serverVersion: Int,
      escapeSyntaxCallMode: EscapeSyntaxCallMode
  ): JdbcCallParseInfo = {
    var sql = jdbcSql
    var isFunction = false
    var outParamBeforeFunc = false

    val len = jdbcSql.length()
    var state = 1
    var inQuotes = false
    var inEscape = false
    var startIndex = -1
    var endIndex = -1
    var syntaxError = false
    var i = 0

    while (i < len && !syntaxError) {
      val ch = jdbcSql.charAt(i)

      state match {
        case 1 =>
          if (ch == '{') { i += 1; state += 1 }
          else if (Character.isWhitespace(ch)) { i += 1 }
          else { i = len }

        case 2 =>
          if (ch == '?') {
            outParamBeforeFunc = true
            isFunction = true
            i += 1; state += 1
          } else if (ch == 'c' || ch == 'C') {
            state += 3
          } else if (Character.isWhitespace(ch)) { i += 1 }
          else { syntaxError = true }

        case 3 =>
          if (ch == '=') { i += 1; state += 1 }
          else if (Character.isWhitespace(ch)) { i += 1 }
          else { syntaxError = true }

        case 4 =>
          if (ch == 'c' || ch == 'C') { state += 1 }
          else if (Character.isWhitespace(ch)) { i += 1 }
          else { syntaxError = true }

        case 5 =>
          if (
            (ch == 'c' || ch == 'C') && i + 4 <= len && "call".equalsIgnoreCase(
              jdbcSql.substring(i, i + 4)
            )
          ) {
            isFunction = true
            i += 4; state += 1
          } else if (Character.isWhitespace(ch)) { i += 1 }
          else { syntaxError = true }

        case 6 =>
          if (Character.isWhitespace(ch)) {
            i += 1; state += 1; startIndex = i
          } else { syntaxError = true }

        case 7 =>
          if (ch == '\'') { inQuotes = !inQuotes; i += 1 }
          else if (inQuotes && ch == '\\' && !stdStrings) { i += 2 }
          else if (!inQuotes && ch == '{') { inEscape = !inEscape; i += 1 }
          else if (!inQuotes && ch == '}') {
            if (!inEscape) { endIndex = i; i += 1; state += 1 }
            else { inEscape = false }
          } else if (!inQuotes && ch == ';') { syntaxError = true }
          else { i += 1 }

        case 8 =>
          if (Character.isWhitespace(ch)) { i += 1 }
          else { syntaxError = true }

        case _ =>
          throw new IllegalStateException("somehow got into bad state " + state)
      }
    }

    if (i == len && !syntaxError) {
      if (state == 1) {
        // Not an escaped syntax. Detect PostgreSQL native CALL.
        i = 0
        while (i < len && Character.isWhitespace(jdbcSql.charAt(i))) { i += 1 }
        if (i < len - 5) {
          val ch = jdbcSql.charAt(i)
          if (
            (ch == 'c' || ch == 'C') && "call".equalsIgnoreCase(
              jdbcSql.substring(i, i + 4)
            )
            && Character.isWhitespace(jdbcSql.charAt(i + 4))
          ) {
            isFunction = true
          }
        }
        return new JdbcCallParseInfo(sql, isFunction)
      }
      if (state != 8) {
        syntaxError = true
      }
    }

    if (syntaxError) {
      throw new PSQLException(
        GT.tr(
          "Malformed function or procedure escape syntax at offset {0}.",
          i.asInstanceOf[AnyRef]
        ),
        PSQLState.STATEMENT_NOT_ALLOWED_IN_FUNCTION_CALL
      )
    }

    val prefix: String =
      if (
        escapeSyntaxCallMode == EscapeSyntaxCallMode.SELECT || serverVersion < 110000
        || (outParamBeforeFunc && escapeSyntaxCallMode == EscapeSyntaxCallMode.CALL_IF_NO_RETURN)
      )
        "select * from "
      else "call "

    val suffix: String =
      if (prefix == "select * from ") " as result"
      else ""

    val s = jdbcSql.substring(startIndex, endIndex)
    val prefixLength = prefix.length
    val sb = new StringBuilder(
      prefixLength + jdbcSql.length + suffix.length + 10
    )
    sb.append(prefix)
    sb.append(s)

    val opening = s.indexOf('(') + 1
    if (opening == 0) {
      sb.append(if (outParamBeforeFunc) "(?)" else "()")
    } else if (outParamBeforeFunc) {
      var needComma = false
      var j = opening + prefixLength
      while (j < sb.length) {
        val c = sb.charAt(j)
        if (c == ')') { j = sb.length } // break
        else if (!Character.isWhitespace(c)) {
          needComma = true; j = sb.length
        } // break
        else { j += 1 }
      }
      if (needComma) {
        sb.insert(opening + prefixLength, "?,")
      } else {
        sb.insert(opening + prefixLength, "?")
      }
    }

    if (suffix.nonEmpty) {
      sql = sb.append(suffix).toString()
    } else {
      sql = sb.toString()
    }
    new JdbcCallParseInfo(sql, isFunction)
  }

  @throws[SQLException]
  def replaceProcessing(
      sql: String,
      replaceProcessingEnabled: Boolean,
      standardConformingStrings: Boolean
  ): String = {
    if (replaceProcessingEnabled) {
      val len = sql.length()
      val chars = sql.toCharArray()
      val newsql = new StringBuilder(len)
      var i = 0
      while (i < len) {
        i = parseSql(chars, i, newsql, false, standardConformingStrings)
        if (i < len) {
          newsql.append(chars(i))
          i += 1
        }
      }
      newsql.toString()
    } else {
      sql
    }
  }

  @throws[SQLException]
  private def parseSql(
      sql: Array[Char],
      startI: Int,
      newsql: StringBuilder,
      stopOnComma: Boolean,
      stdStrings: Boolean
  ): Int = {
    import SqlParseState._
    var state: SqlParseState = IN_SQLCODE
    val len = sql.length
    var nestedParenthesis = 0
    var endOfNested = false

    var i = startI - 1
    while (!endOfNested && { i += 1; i < len }) {
      val c = sql(i)

      state match {
        case IN_SQLCODE =>
          if (c == '$') {
            val i0 = i
            i = parseDollarQuotes(sql, i)
            checkParsePosition(
              i,
              len,
              i0,
              sql,
              "Unterminated dollar quote started at position {0} in SQL {1}. Expected terminating $$"
            )
            newsql.appendAll(sql, i0, i - i0 + 1)
          } else if (c == '\'') {
            val i0 = i
            i = parseSingleQuotes(sql, i, stdStrings)
            checkParsePosition(
              i,
              len,
              i0,
              sql,
              "Unterminated string literal started at position {0} in SQL {1}. Expected ' char"
            )
            newsql.appendAll(sql, i0, i - i0 + 1)
          } else if (c == '"') {
            val i0 = i
            i = parseDoubleQuotes(sql, i)
            checkParsePosition(
              i,
              len,
              i0,
              sql,
              "Unterminated identifier started at position {0} in SQL {1}. Expected \" char"
            )
            newsql.appendAll(sql, i0, i - i0 + 1)
          } else if (c == '/') {
            val i0 = i
            i = parseBlockComment(sql, i)
            checkParsePosition(
              i,
              len,
              i0,
              sql,
              "Unterminated block comment started at position {0} in SQL {1}. Expected */ sequence"
            )
            newsql.appendAll(sql, i0, i - i0 + 1)
          } else if (c == '-') {
            val i0 = i
            i = parseLineComment(sql, i)
            newsql.appendAll(sql, i0, i - i0 + 1)
          } else if (c == '(') {
            nestedParenthesis += 1
            newsql.append(c)
          } else if (c == ')') {
            nestedParenthesis -= 1
            if (nestedParenthesis < 0) {
              endOfNested = true
            } else {
              newsql.append(c)
            }
          } else if (stopOnComma && c == ',' && nestedParenthesis == 0) {
            endOfNested = true
          } else if (c == '{') {
            if (i + 1 < len) {
              val availableStates = SqlParseState.VALUES
              var matched = false
              var j = 1
              while (j < availableStates.length && !matched) {
                val availableState = availableStates(j)
                val matchedPosition =
                  availableState.getMatchedPosition(sql, i + 1)
                if (matchedPosition != 0) {
                  i += matchedPosition
                  if (availableState.replacementKeyword != null) {
                    newsql.append(availableState.replacementKeyword.nn)
                  }
                  state = availableState
                  matched = true
                }
                j += 1
              }
              if (!matched) {
                newsql.append(c)
              }
            } else {
              newsql.append(c)
            }
          } else {
            newsql.append(c)
          }

        case ESC_FUNCTION =>
          i = escapeFunction(sql, i, newsql, stdStrings)
          state = IN_SQLCODE

        case ESC_DATE | ESC_TIME | ESC_TIMESTAMP | ESC_OUTERJOIN |
            ESC_ESCAPECHAR =>
          if (c == '}') {
            state = IN_SQLCODE
          } else {
            newsql.append(c)
          }
      }
    }
    i
  }

  private def findOpenParenthesis(sql: Array[Char], i: Int): Int = {
    var posArgs = i
    while (posArgs < sql.length && sql(posArgs) != '(') {
      posArgs += 1
    }
    posArgs
  }

  @throws[PSQLException]
  private def checkParsePosition(
      i: Int,
      len: Int,
      i0: Int,
      sql: Array[Char],
      message: String
  ): Unit = {
    if (i < len) return
    throw new PSQLException(
      GT.tr(
        message,
        i0.asInstanceOf[AnyRef],
        new String(sql).asInstanceOf[AnyRef]
      ),
      PSQLState.SYNTAX_ERROR
    )
  }

  @throws[SQLException]
  private def escapeFunction(
      sql: Array[Char],
      startI: Int,
      newsql: StringBuilder,
      stdStrings: Boolean
  ): Int = {
    var i = startI
    val argPos = findOpenParenthesis(sql, i)
    if (argPos < sql.length) {
      val functionName = new String(sql, i, argPos - i).trim()
      i = argPos + 1
      i = escapeFunctionArguments(newsql, functionName, sql, i, stdStrings)
    }
    i += 1
    while (i < sql.length && sql(i) != '}') {
      newsql.append(sql(i))
      i += 1
    }
    i
  }

  @throws[SQLException]
  private def escapeFunctionArguments(
      newsql: StringBuilder,
      functionName: String,
      sql: Array[Char],
      startI: Int,
      stdStrings: Boolean
  ): Int = {
    val parsedArgs = new ArrayList[CharSequence](3)
    var i = startI
    var continue = true
    while (continue) {
      val arg = new StringBuilder()
      val lastPos = i
      i = parseSql(sql, i, arg, true, stdStrings)
      if (i != lastPos) {
        parsedArgs.add(arg)
      }
      if (i >= sql.length || sql(i) != ',') {
        continue = false
      } else {
        i += 1
      }
    }
    val handler = EscapedFunctions2.getFunction(functionName)
    if (handler == null) {
      newsql.append(functionName)
      EscapedFunctions2.appendCall(newsql, "(", ",", ")", parsedArgs)
      return i
    }
    handler(newsql, parsedArgs)
    i
  }

  val QUOTE_OR_ALPHABETIC_MARKER: Array[Char] = Array('"', '0')
  val QUOTE_OR_ALPHABETIC_MARKER_OR_PARENTHESIS: Array[Char] =
    Array('"', '0', '(')
  val SINGLE_QUOTE: Array[Char] = Array('\'')
}

private[core] enum SqlParseState(
    val escapeKeyword: Array[Char],
    val allowedValues: Array[Char],
    val replacementKeyword: String | Null
) {
  case IN_SQLCODE extends SqlParseState(Array.empty, Array.empty, null)
  case ESC_DATE
      extends SqlParseState("d".toCharArray, Parser.SINGLE_QUOTE, "DATE ")
  case ESC_TIME
      extends SqlParseState("t".toCharArray, Parser.SINGLE_QUOTE, "TIME ")
  case ESC_TIMESTAMP
      extends SqlParseState("ts".toCharArray, Parser.SINGLE_QUOTE, "TIMESTAMP ")
  case ESC_FUNCTION
      extends SqlParseState(
        "fn".toCharArray,
        Parser.QUOTE_OR_ALPHABETIC_MARKER,
        null
      )
  case ESC_OUTERJOIN
      extends SqlParseState(
        "oj".toCharArray,
        Parser.QUOTE_OR_ALPHABETIC_MARKER_OR_PARENTHESIS,
        null
      )
  case ESC_ESCAPECHAR
      extends SqlParseState(
        "escape".toCharArray,
        Parser.SINGLE_QUOTE,
        "ESCAPE "
      )

  private def startMatches(sql: Array[Char], pos: Int): Boolean = {
    var p = pos
    var matched = true
    var i = 0
    while (matched && i < escapeKeyword.length) {
      if (p >= sql.length) { matched = false }
      else {
        val curr = sql(p)
        p += 1
        if (
          curr != escapeKeyword(i) && curr != Character.toUpperCase(
            escapeKeyword(i)
          )
        ) {
          matched = false
        }
      }
      i += 1
    }
    matched && p < sql.length
  }

  def getMatchedPosition(sql: Array[Char], pos: Int): Int = {
    if (!startMatches(sql, pos)) return 0
    var newPos = pos + escapeKeyword.length
    var curr = sql(newPos)
    while (curr == ' ') {
      newPos += 1
      if (newPos >= sql.length) return 0
      curr = sql(newPos)
    }
    var i = 0
    while (i < allowedValues.length) {
      val c = allowedValues(i)
      if (curr == c || (c == '0' && Character.isLetter(curr))) {
        return newPos - pos
      }
      i += 1
    }
    0
  }
}

object SqlParseState {
  val VALUES: Array[SqlParseState] = SqlParseState.values
}
