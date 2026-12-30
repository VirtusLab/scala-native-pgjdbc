/*
 * Copyright (c) 2006, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.jdbc.EscapeSyntaxCallMode
import org.postgresql.jdbc.EscapedFunctions2
import org.postgresql.util.GT
import org.postgresql.util.IntList
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.sql.SQLException
import java.util.ArrayList
import java.util.Collections
import java.util.List

import scala.util.boundary
import scala.util.boundary.break

/** Basic query parser infrastructure. Note: This class should not be
  * considered as pgjdbc public API.
  *
  * @author
  *   Michael Paesold (mpaesold@gmx.at)
  * @author
  *   Christopher Deckers (chrriis@gmail.com)
  */
class Parser

object Parser {

  /** Parses JDBC query into PostgreSQL's native format. Several queries might
    * be given if separated by semicolon.
    *
    * @param query
    *   jdbc query to parse
    * @param standardConformingStrings
    *   whether to allow backslashes to be used as escape characters in single
    *   quote literals
    * @param withParameters
    *   whether to replace ?, ? with $1, $2, etc
    * @param splitStatements
    *   whether to split statements by semicolon
    * @param isBatchedReWriteConfigured
    *   whether re-write optimization is enabled
    * @param quoteReturningIdentifiers
    *   whether to quote identifiers returned using returning clause
    * @param returningColumnNames
    *   for simple insert, update, delete add returning with given column names
    * @return
    *   list of native queries
    * @throws SQLException
    *   if unable to add returning clause (invalid column names)
    */
  @throws[SQLException]
  def parseJdbcSql(
      query: String,
      standardConformingStrings: Boolean,
      withParameters: Boolean,
      splitStatements: Boolean,
      isBatchedReWriteConfigured: Boolean,
      quoteReturningIdentifiers: Boolean,
      returningColumnNamesArgs: String*
  ): List[NativeQuery] = boundary {
    val returningColumnNames: Array[String] | Null =
      if (returningColumnNamesArgs == null) null
      else returningColumnNamesArgs.toArray
    if (
      !withParameters && !splitStatements &&
      returningColumnNames != null && returningColumnNames.length == 0
    ) {
      break(
        Collections.singletonList(
          new NativeQuery(
            query,
            SqlCommand.createStatementTypeInfo(SqlCommandType.BLANK)
          )
        )
      )
    }

    var fragmentStart = 0
    var inParen = 0

    val aChars: Array[Char] = query.toCharArray()

    val nativeSql = new java.lang.StringBuilder(query.length() + 10)
    var bindPositions: IntList = null // initialized on demand
    var nativeQueries: List[NativeQuery] = null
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
    var currentCommandType: SqlCommandType = SqlCommandType.BLANK
    var prevCommandType: SqlCommandType = SqlCommandType.BLANK
    var numberOfStatements = 0

    var whitespaceOnly = true
    var keyWordCount = 0
    var keywordStart = -1
    var keywordEnd = -1
    /*
    loop through looking for keywords, single quotes, double quotes, comments, dollar quotes,
    parenthesis, ? and ;
    for single/double/dollar quotes, and comments we just want to move the index
     */
    var i = 0
    while (i < aChars.length) {
      val aChar: Char = aChars(i)
      var isKeyWordChar = false
      // ';' is ignored as it splits the queries. We do have to deal with ; in BEGIN ATOMIC functions
      whitespaceOnly &= aChar == ';' || Character.isWhitespace(aChar)
      keywordEnd = i // parseSingleQuotes, parseDoubleQuotes, etc move index so we keep old value
      aChar match {
        case '\'' => // single-quotes
          i = Parser.parseSingleQuotes(aChars, i, standardConformingStrings)

        case '"' => // double-quotes
          i = Parser.parseDoubleQuotes(aChars, i)

        case '-' => // possibly -- style comment
          i = Parser.parseLineComment(aChars, i)

        case '/' => // possibly /* */ style comment
          i = Parser.parseBlockComment(aChars, i)

        case '$' => // possibly dollar quote start
          i = Parser.parseDollarQuotes(aChars, i)

        // case '(' moved below to parse "values(" properly

        case ')' =>
          inParen -= 1
          if (inParen == 0 && isValuesFound && !valuesParenthesisCloseFound) {
            // If original statement is multi-values like VALUES (...), (...), ... then
            // search for the latest closing paren
            valuesParenthesisClosePosition = nativeSql.length() + i - fragmentStart
          }

        case '?' =>
          nativeSql.append(aChars, fragmentStart, i - fragmentStart)
          if (i + 1 < aChars.length && aChars(i + 1) == '?') /* replace ?? with ? */ {
            nativeSql.append('?')
            i += 1 // make sure the coming ? is not treated as a bind
          } else {
            if (!withParameters) {
              nativeSql.append('?')
            } else {
              if (bindPositions == null) {
                bindPositions = new IntList()
              }
              bindPositions.add(nativeSql.length())
              val bindIndex = bindPositions.size()
              nativeSql.append(NativeQuery.bindName(bindIndex))
            }
          }
          fragmentStart = i + 1

        case ';' =>
          // we don't split the queries if BEGIN ATOMIC is present
          if (!isBeginAtomicPresent && inParen == 0) {
            if (!whitespaceOnly) {
              numberOfStatements += 1
              nativeSql.append(aChars, fragmentStart, i - fragmentStart)
              whitespaceOnly = true
            }
            fragmentStart = i + 1
            if (nativeSql.length() > 0) {
              if (
                addReturning(
                  nativeSql,
                  currentCommandType,
                  returningColumnNames,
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
                  !isValuesFound || !isCurrentReWriteCompatible || valuesParenthesisClosePosition == -1 ||
                  (bindPositions != null &&
                    valuesParenthesisClosePosition < bindPositions.get(bindPositions.size() - 1))
                ) {
                  valuesParenthesisOpenPosition = -1
                  valuesParenthesisClosePosition = -1
                }

                nativeQueries.add(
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
                      nativeQueries.size()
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
              // Prepare for next query
              if (bindPositions != null) {
                bindPositions.clear()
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
            // When we are inside a keyword, we need to detect keyword end boundary
            // Note that isKeyWordChar is initialized to false before the switch, so
            // all other characters would result in isKeyWordChar=false
            isKeyWordChar = isIdentifierContChar(aChar)
          } else {
            // Not in keyword, so just detect next keyword start
            isKeyWordChar = isIdentifierStartChar(aChar)
            if (isKeyWordChar) {
              keywordStart = i
              if (valuesParenthesisOpenPosition != -1 && inParen == 0) {
                // When the statement already has multi-values, stop looking for more of them
                // Since values(?,?),(?,?),... should not contain keywords in the middle
                valuesParenthesisCloseFound = true
              }
            }
          }
      }
      if (keywordStart >= 0 && (i == aChars.length - 1 || !isKeyWordChar)) {
        val wordLength = (if (isKeyWordChar) i + 1 else keywordEnd) - keywordStart
        if (currentCommandType == SqlCommandType.BLANK) {
          if (wordLength == 6 && parseCreateKeyword(aChars, keywordStart)) {
            currentCommandType = SqlCommandType.CREATE
          } else if (wordLength == 5 && parseAlterKeyword(aChars, keywordStart)) {
            currentCommandType = SqlCommandType.ALTER
          } else if (wordLength == 6 && parseUpdateKeyword(aChars, keywordStart)) {
            currentCommandType = SqlCommandType.UPDATE
          } else if (wordLength == 6 && parseDeleteKeyword(aChars, keywordStart)) {
            currentCommandType = SqlCommandType.DELETE
          } else if (wordLength == 4 && parseMoveKeyword(aChars, keywordStart)) {
            currentCommandType = SqlCommandType.MOVE
          } else if (wordLength == 6 && parseSelectKeyword(aChars, keywordStart)) {
            currentCommandType = SqlCommandType.SELECT
          } else if (wordLength == 4 && parseWithKeyword(aChars, keywordStart)) {
            currentCommandType = SqlCommandType.WITH
          } else if (wordLength == 6 && parseInsertKeyword(aChars, keywordStart)) {
            if (!isInsertPresent && (nativeQueries == null || nativeQueries.isEmpty())) {
              // Only allow rewrite for insert command starting with the insert keyword.
              // Else, too many risks of wrong interpretation.
              isCurrentReWriteCompatible = keyWordCount == 0
              isInsertPresent = true
              currentCommandType = SqlCommandType.INSERT
            } else {
              isCurrentReWriteCompatible = false
            }
          }

        } else if (currentCommandType == SqlCommandType.WITH && inParen == 0) {
          val command: SqlCommandType | Null =
            parseWithCommandType(aChars, i, keywordStart, wordLength)
          if (command != null) {
            currentCommandType = command.nn
          }
        } else if (currentCommandType == SqlCommandType.CREATE) {
          /*
          We are looking for BEGIN ATOMIC
           */
          if (wordLength == 5 && parseBeginKeyword(aChars, keywordStart)) {
            isBeginPresent = true
          } else {
            // found begin, now look for atomic
            if (isBeginPresent) {
              if (wordLength == 6 && parseAtomicKeyword(aChars, keywordStart)) {
                isBeginAtomicPresent = true
              }
              // either way we reset beginFound
              isBeginPresent = false
            }
          }
        }
        if (inParen != 0 || aChar == ')') {
          // RETURNING and VALUES cannot be present in parentheses
        } else if (wordLength == 9 && parseReturningKeyword(aChars, keywordStart)) {
          isReturningPresent = true
        } else if (wordLength == 6 && parseValuesKeyword(aChars, keywordStart)) {
          isValuesFound = true
        }
        keywordStart = -1
        keyWordCount += 1
      }
      if (aChar == '(') {
        inParen += 1
        if (inParen == 1 && isValuesFound && valuesParenthesisOpenPosition == -1) {
          valuesParenthesisOpenPosition = nativeSql.length() + i - fragmentStart
        }
      }
      i += 1
    }

    if (
      !isValuesFound || !isCurrentReWriteCompatible || valuesParenthesisClosePosition == -1 ||
      (bindPositions != null &&
        valuesParenthesisClosePosition < bindPositions.get(bindPositions.size() - 1))
    ) {
      valuesParenthesisOpenPosition = -1
      valuesParenthesisClosePosition = -1
    }

    if (fragmentStart < aChars.length && !whitespaceOnly) {
      nativeSql.append(aChars, fragmentStart, aChars.length - fragmentStart)
    } else {
      if (numberOfStatements > 1) {
        isReturningPresent = false
        currentCommandType = SqlCommandType.BLANK
      } else if (numberOfStatements == 1) {
        isReturningPresent = isReturningPresentPrev
        currentCommandType = prevCommandType
      }
    }

    if (nativeSql.length() == 0) {
      break(if (nativeQueries != null) nativeQueries else Collections.emptyList[NativeQuery]())
    }

    if (
      addReturning(
        nativeSql,
        currentCommandType,
        returningColumnNames,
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
        if (nativeQueries == null) 0 else nativeQueries.size()
      )
    )

    if (nativeQueries == null) {
      break(Collections.singletonList(lastQuery))
    }

    if (!whitespaceOnly) {
      nativeQueries.add(lastQuery)
    }
    nativeQueries
  }

  private def parseWithCommandType(
      aChars: Array[Char],
      i: Int,
      keywordStart: Int,
      wordLength: Int
  ): SqlCommandType | Null = {
    // This parses `with x as (...) ...`
    // Corner case is `with select as (insert ..) select * from select
    val command: SqlCommandType | Null =
      if (wordLength == 6 && parseUpdateKeyword(aChars, keywordStart)) {
        SqlCommandType.UPDATE
      } else if (wordLength == 6 && parseDeleteKeyword(aChars, keywordStart)) {
        SqlCommandType.DELETE
      } else if (wordLength == 6 && parseInsertKeyword(aChars, keywordStart)) {
        SqlCommandType.INSERT
      } else if (wordLength == 6 && parseSelectKeyword(aChars, keywordStart)) {
        SqlCommandType.SELECT
      } else {
        null
      }
    // Scala Native: if/else and a loop flag, not nested boundaries (a break then throws, and a throw on Native
    // runs the system unwinder; see escapeFunctionArguments).
    if (command == null) {
      null
    } else {
      // update/delete/insert/select keyword detected
      // Check if `AS` follows
      var nextInd = i
      // The loop should skip whitespace and comments
      var skipping = true
      while (skipping && nextInd < aChars.length) {
        val nextChar = aChars(nextInd)
        if (nextChar == '-') {
          nextInd = Parser.parseLineComment(aChars, nextInd)
        } else if (nextChar == '/') {
          nextInd = Parser.parseBlockComment(aChars, nextInd)
        } else if (!Character.isWhitespace(nextChar)) {
          skipping = false
        }
        if (skipping) {
          nextInd += 1
        }
      }
      if (
        nextInd + 2 >= aChars.length ||
        (!parseAsKeyword(aChars, nextInd) ||
          isIdentifierContChar(aChars(nextInd + 2)))
      ) {
        command
      } else {
        null
      }
    }
  }

  @throws[SQLException]
  private def addReturning(
      nativeSql: java.lang.StringBuilder,
      currentCommandType: SqlCommandType,
      returningColumnNames: Array[String] | Null,
      isReturningPresent: Boolean,
      quoteReturningIdentifiers: Boolean
  ): Boolean = boundary {
    if (isReturningPresent || returningColumnNames.nn.length == 0) {
      break(false)
    }
    if (
      currentCommandType != SqlCommandType.INSERT &&
      currentCommandType != SqlCommandType.UPDATE &&
      currentCommandType != SqlCommandType.DELETE &&
      currentCommandType != SqlCommandType.WITH
    ) {
      break(false)
    }

    val names: Array[String] = returningColumnNames.nn
    nativeSql.append("\nRETURNING ")
    if (names.length == 1 && names(0).charAt(0) == '*') {
      nativeSql.append('*')
      break(true)
    }
    var col = 0
    while (col < names.length) {
      val columnName = names(col)
      if (col > 0) {
        nativeSql.append(", ")
      }
      /*
      If the client quotes identifiers then doing so again would create an error
       */
      if (quoteReturningIdentifiers) {
        Utils.escapeIdentifier(nativeSql, columnName)
      } else {
        nativeSql.append(columnName)
      }
      col += 1
    }
    true
  }

  /** Converts [[IntList]] to `int[]`. A `null` collection is converted to
    * `null` array.
    *
    * @param list
    *   input list
    * @return
    *   output array
    */
  private def toIntArray(list: IntList | Null): Array[Int] | Null = {
    if (list == null) {
      null
    } else {
      list.nn.toArray()
    }
  }

  /** Find the end of the single-quoted string starting at the given offset.
    *
    * Note: for `'single '' quote in string'`, this method currently returns
    * the offset of first `'` character after the initial one. The caller must
    * call the method a second time for the second part of the quoted string.
    *
    * @param query
    *   query
    * @param offset
    *   start offset
    * @param standardConformingStrings
    *   standard conforming strings
    * @return
    *   position of the end of the single-quoted string
    */
  def parseSingleQuotes(
      query: Array[Char],
      offsetArg: Int,
      standardConformingStringsArg: Boolean
  ): Int = boundary {
    var offset = offsetArg
    var standardConformingStrings = standardConformingStringsArg
    // check for escape string syntax (E'')
    if (
      standardConformingStrings &&
      offset >= 2 &&
      (query(offset - 1) == 'e' || query(offset - 1) == 'E') &&
      charTerminatesIdentifier(query(offset - 2))
    ) {
      standardConformingStrings = false
    }

    if (standardConformingStrings) {
      // do NOT treat backslashes as escape characters
      while ({ offset += 1; offset < query.length }) {
        if (query(offset) == '\'') {
          break(offset)
        }
      }
    } else {
      // treat backslashes as escape characters
      while ({ offset += 1; offset < query.length }) {
        query(offset) match {
          case '\\' =>
            offset += 1
          case '\'' =>
            break(offset)
          case _ =>
        }
      }
    }

    query.length
  }

  /** Find the end of the double-quoted string starting at the given offset.
    *
    * Note: for `"double "" quote in string"`, this method currently returns
    * the offset of first `"` character after the initial one. The caller must
    * call the method a second time for the second part of the quoted string.
    *
    * @param query
    *   query
    * @param offset
    *   start offset
    * @return
    *   position of the end of the double-quoted string
    */
  def parseDoubleQuotes(query: Array[Char], offsetArg: Int): Int = {
    var offset = offsetArg
    while ({ offset += 1; offset < query.length && query(offset) != '"' }) {
      // do nothing
    }
    offset
  }

  /** Test if the dollar character (`$`) at the given offset starts a
    * dollar-quoted string and return the offset of the ending dollar
    * character.
    *
    * @param query
    *   query
    * @param offset
    *   start offset
    * @return
    *   offset of the ending dollar character
    */
  def parseDollarQuotes(query: Array[Char], offsetArg: Int): Int = {
    var offset = offsetArg
    if (
      offset + 1 < query.length &&
      (offset == 0 || !isIdentifierContChar(query(offset - 1)))
    ) {
      var endIdx = -1
      if (query(offset + 1) == '$') {
        endIdx = offset + 1
      } else if (isDollarQuoteStartChar(query(offset + 1))) {
        boundary[Unit] {
          var d = offset + 2
          while (d < query.length) {
            if (query(d) == '$') {
              endIdx = d
              break()
            } else if (!isDollarQuoteContChar(query(d))) {
              break()
            }
            d += 1
          }
        }
      }
      if (endIdx > 0) {
        // found; note: tag includes start and end $ character
        val tagIdx = offset
        val tagLen = endIdx - offset + 1
        offset = endIdx // loop continues at endIdx + 1
        boundary[Unit] {
          offset += 1
          while (offset < query.length) {
            if (query(offset) == '$' && subArraysEqual(query, tagIdx, offset, tagLen)) {
              offset += tagLen - 1
              break()
            }
            offset += 1
          }
        }
      }
    }
    offset
  }

  /** Test if the `-` character at `offset` starts a `--` style line comment,
    * and return the position of the first `\r` or `\n` character.
    *
    * @param query
    *   query
    * @param offset
    *   start offset
    * @return
    *   position of the first `\r` or `\n` character
    */
  def parseLineComment(query: Array[Char], offsetArg: Int): Int = {
    var offset = offsetArg
    if (offset + 1 < query.length && query(offset + 1) == '-') {
      boundary[Unit] {
        while (offset + 1 < query.length) {
          offset += 1
          if (query(offset) == '\r' || query(offset) == '\n') {
            break()
          }
        }
      }
    }
    offset
  }

  /** Test if the `/` character at `offset` starts a block comment, and return
    * the position of the last `/` character.
    *
    * @param query
    *   query
    * @param offset
    *   start offset
    * @return
    *   position of the last `/` character
    */
  def parseBlockComment(query: Array[Char], offsetArg: Int): Int = {
    var offset = offsetArg
    if (offset + 1 < query.length && query(offset + 1) == '*') {
      // /* /* */ */ nest, according to SQL spec
      var level = 1
      boundary[Unit] {
        offset += 2
        while (offset < query.length) {
          query(offset - 1) match {
            case '*' =>
              if (query(offset) == '/') {
                level -= 1
                offset += 1 // don't parse / in */* twice
              }
            case '/' =>
              if (query(offset) == '*') {
                level += 1
                offset += 1 // don't parse * in /*/ twice
              }
            case _ =>
          }

          if (level == 0) {
            offset -= 1 // reset position to last '/' char
            break()
          }
          offset += 1
        }
      }
    }
    offset
  }

  /** Parse string to check presence of DELETE keyword regardless of case. The
    * initial character is assumed to have been matched.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseDeleteKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) {
      false
    } else {
      (query(offset) | 32) == 'd' &&
      (query(offset + 1) | 32) == 'e' &&
      (query(offset + 2) | 32) == 'l' &&
      (query(offset + 3) | 32) == 'e' &&
      (query(offset + 4) | 32) == 't' &&
      (query(offset + 5) | 32) == 'e'
    }
  }

  /** Parse string to check presence of INSERT keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseInsertKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 7)) {
      false
    } else {
      (query(offset) | 32) == 'i' &&
      (query(offset + 1) | 32) == 'n' &&
      (query(offset + 2) | 32) == 's' &&
      (query(offset + 3) | 32) == 'e' &&
      (query(offset + 4) | 32) == 'r' &&
      (query(offset + 5) | 32) == 't'
    }
  }

  /** Parse string to check presence of BEGIN keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseBeginKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) {
      false
    } else {
      (query(offset) | 32) == 'b' &&
      (query(offset + 1) | 32) == 'e' &&
      (query(offset + 2) | 32) == 'g' &&
      (query(offset + 3) | 32) == 'i' &&
      (query(offset + 4) | 32) == 'n'
    }
  }

  /** Parse string to check presence of ATOMIC keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseAtomicKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 7)) {
      false
    } else {
      (query(offset) | 32) == 'a' &&
      (query(offset + 1) | 32) == 't' &&
      (query(offset + 2) | 32) == 'o' &&
      (query(offset + 3) | 32) == 'm' &&
      (query(offset + 4) | 32) == 'i' &&
      (query(offset + 5) | 32) == 'c'
    }
  }

  /** Parse string to check presence of MOVE keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseMoveKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 4)) {
      false
    } else {
      (query(offset) | 32) == 'm' &&
      (query(offset + 1) | 32) == 'o' &&
      (query(offset + 2) | 32) == 'v' &&
      (query(offset + 3) | 32) == 'e'
    }
  }

  /** Parse string to check presence of RETURNING keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseReturningKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 9)) {
      false
    } else {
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
  }

  /** Parse string to check presence of SELECT keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseSelectKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) {
      false
    } else {
      (query(offset) | 32) == 's' &&
      (query(offset + 1) | 32) == 'e' &&
      (query(offset + 2) | 32) == 'l' &&
      (query(offset + 3) | 32) == 'e' &&
      (query(offset + 4) | 32) == 'c' &&
      (query(offset + 5) | 32) == 't'
    }
  }

  /** Parse string to check presence of CREATE keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseAlterKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 5)) {
      false
    } else {
      (query(offset) | 32) == 'a' &&
      (query(offset + 1) | 32) == 'l' &&
      (query(offset + 2) | 32) == 't' &&
      (query(offset + 3) | 32) == 'e' &&
      (query(offset + 4) | 32) == 'r'
    }
  }

  /** Parse string to check presence of CREATE keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseCreateKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) {
      false
    } else {
      (query(offset) | 32) == 'c' &&
      (query(offset + 1) | 32) == 'r' &&
      (query(offset + 2) | 32) == 'e' &&
      (query(offset + 3) | 32) == 'a' &&
      (query(offset + 4) | 32) == 't' &&
      (query(offset + 5) | 32) == 'e'
    }
  }

  /** Parse string to check presence of UPDATE keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseUpdateKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) {
      false
    } else {
      (query(offset) | 32) == 'u' &&
      (query(offset + 1) | 32) == 'p' &&
      (query(offset + 2) | 32) == 'd' &&
      (query(offset + 3) | 32) == 'a' &&
      (query(offset + 4) | 32) == 't' &&
      (query(offset + 5) | 32) == 'e'
    }
  }

  /** Parse string to check presence of VALUES keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseValuesKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 6)) {
      false
    } else {
      (query(offset) | 32) == 'v' &&
      (query(offset + 1) | 32) == 'a' &&
      (query(offset + 2) | 32) == 'l' &&
      (query(offset + 3) | 32) == 'u' &&
      (query(offset + 4) | 32) == 'e' &&
      (query(offset + 5) | 32) == 's'
    }
  }

  /** Faster version of [[java.lang.Long#parseLong(String)]] when parsing a
    * substring is required
    *
    * @param s
    *   string to parse
    * @param beginIndex
    *   begin index
    * @param endIndex
    *   end index
    * @return
    *   long value
    */
  def parseLong(s: String, beginIndexArg: Int, endIndex: Int): Long = {
    var beginIndex = beginIndexArg
    // Fallback to default implementation in case the string is long
    if (endIndex - beginIndex > 16) {
      java.lang.Long.parseLong(s.substring(beginIndex, endIndex))
    } else {
      var res: Long = digitAt(s, beginIndex)
      beginIndex += 1
      while (beginIndex < endIndex) {
        res = res * 10 + digitAt(s, beginIndex)
        beginIndex += 1
      }
      res
    }
  }

  /** Parse string to check presence of WITH keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseWithKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 4)) {
      false
    } else {
      (query(offset) | 32) == 'w' &&
      (query(offset + 1) | 32) == 'i' &&
      (query(offset + 2) | 32) == 't' &&
      (query(offset + 3) | 32) == 'h'
    }
  }

  /** Parse string to check presence of AS keyword regardless of case.
    *
    * @param query
    *   char[] of the query statement
    * @param offset
    *   position of query to start checking
    * @return
    *   boolean indicates presence of word
    */
  def parseAsKeyword(query: Array[Char], offset: Int): Boolean = {
    if (query.length < (offset + 2)) {
      false
    } else {
      (query(offset) | 32) == 'a' &&
      (query(offset + 1) | 32) == 's'
    }
  }

  /** Returns true if a given string `s` has digit at position `pos`.
    * @param s
    *   input string
    * @param pos
    *   position (0-based)
    * @return
    *   true if input string s has digit at position pos
    */
  def isDigitAt(s: String, pos: Int): Boolean =
    pos > 0 && pos < s.length() && Character.isDigit(s.charAt(pos))

  /** Converts digit at position `pos` in string `s` to integer or throws.
    * @param s
    *   input string
    * @param pos
    *   position (0-based)
    * @return
    *   integer value of a digit at position pos
    * @throws NumberFormatException
    *   if character at position pos is not an integer
    */
  def digitAt(s: String, pos: Int): Int = {
    val c: Int = s.charAt(pos) - '0'
    if (c < 0 || c > 9) {
      throw new NumberFormatException("Input string: \"" + s + "\", position: " + pos)
    }
    c
  }

  /** Identifies characters which the backend scanner considers to be
    * whitespace.
    *
    * https://github.com/postgres/postgres/blob/17bb62501787c56e0518e61db13a523d47afd724/src/backend/parser/scan.l#L194-L198
    *
    * @param c
    *   character
    * @return
    *   true if the character is a whitespace character as defined in the
    *   backend's parser
    */
  def isSpace(c: Char): Boolean =
    c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f'

  /** Identifies white space characters which the backend uses to determine if
    * a `String` value needs to be quoted in array representation.
    *
    * https://github.com/postgres/postgres/blob/f2c587067a8eb9cf1c8f009262381a6576ba3dd0/src/backend/utils/adt/arrayfuncs.c#L421-L438
    *
    * @param c
    *   Character to examine.
    * @return
    *   Indication if the character is a whitespace which back end will escape.
    */
  def isArrayWhiteSpace(c: Char): Boolean =
    c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == 0x0b

  /** Returns if the given character is a valid character for an operator in
    * the backend's parser.
    * @param c
    *   character
    * @return
    *   true if the given character is a valid character for an operator in the
    *   backend's parser
    */
  def isOperatorChar(c: Char): Boolean = {
    /*
     * Extracted from operators defined by {self} and {op_chars}
     * in pgsql/src/backend/parser/scan.l.
     */
    ",()[].;:+-*/%^<>=~!@#&|`?".indexOf(c) != -1
  }

  /** Checks if a character is valid as the start of an identifier. PostgreSQL
    * 9.4 allows column names like _, ‿, ⁀, ⁔, ︳, ︴, ﹍, ﹎, ﹏, ＿, so it is
    * assumed isJavaIdentifierPart is good enough for PostgreSQL.
    *
    * @param c
    *   the character to check
    * @return
    *   true if valid as first character of an identifier; false if not
    * @see
    *   <a
    *   href="https://www.postgresql.org/docs/9.6/static/sql-syntax-lexical.html#SQL-SYNTAX-IDENTIFIERS">Identifiers
    *   and Key Words</a>
    */
  def isIdentifierStartChar(c: Char): Boolean = {
    /*
     * PostgreSQL's implementation is located in
     * pgsql/src/backend/parser/scan.l:
     * ident_start    [A-Za-z\200-\377_]
     * ident_cont     [A-Za-z\200-\377_0-9\$]
     * however it is not clear how that interacts with unicode, so we just use Java's implementation.
     */
    Character.isJavaIdentifierStart(c)
  }

  /** Checks if a character is valid as the second or later character of an
    * identifier.
    *
    * @param c
    *   the character to check
    * @return
    *   true if valid as second or later character of an identifier; false if
    *   not
    */
  def isIdentifierContChar(c: Char): Boolean =
    Character.isJavaIdentifierPart(c)

  /** Returns true if the character terminates an identifier.
    * @param c
    *   character
    * @return
    *   true if the character terminates an identifier
    */
  def charTerminatesIdentifier(c: Char): Boolean =
    c == '"' || isSpace(c) || isOperatorChar(c)

  /** Checks if a character is valid as the start of a dollar quoting tag.
    *
    * @param c
    *   the character to check
    * @return
    *   true if valid as first character of a dollar quoting tag; false if not
    */
  def isDollarQuoteStartChar(c: Char): Boolean = {
    /*
     * The allowed dollar quote start and continuation characters
     * must stay in sync with what the backend defines in
     * pgsql/src/backend/parser/scan.l
     *
     * The quoted string starts with $foo$ where "foo" is an optional string
     * in the form of an identifier, except that it may not contain "$",
     * and extends to the first occurrence of an identical string.
     * There is *no* processing of the quoted text.
     */
    c != '$' && isIdentifierStartChar(c)
  }

  /** Checks if a character is valid as the second or later character of a
    * dollar quoting tag.
    *
    * @param c
    *   the character to check
    * @return
    *   true if valid as second or later character of a dollar quoting tag;
    *   false if not
    */
  def isDollarQuoteContChar(c: Char): Boolean =
    c != '$' && isIdentifierContChar(c)

  /** Compares two sub-arrays of the given character array for equalness. If
    * the length is zero, the result is true if and only if the offsets are
    * within the bounds of the array.
    *
    * @param arr
    *   a char array
    * @param offA
    *   first sub-array start offset
    * @param offB
    *   second sub-array start offset
    * @param len
    *   length of the sub arrays to compare
    * @return
    *   true if the sub-arrays are equal; false if not
    */
  private def subArraysEqual(
      arr: Array[Char],
      offA: Int,
      offB: Int,
      len: Int
  ): Boolean = boundary {
    if (
      offA < 0 || offB < 0 ||
      offA >= arr.length || offB >= arr.length ||
      offA + len > arr.length || offB + len > arr.length
    ) {
      break(false)
    }

    var i = 0
    while (i < len) {
      if (arr(offA + i) != arr(offB + i)) {
        break(false)
      }
      i += 1
    }

    true
  }

  /** Converts JDBC-specific callable statement escapes
    * `{ [? =] call <some_function> [(?, [?,..])] }` into the PostgreSQL format
    * which is `select <some_function> (?, [?, ...]) as result` or
    * `select * from <some_function> (?, [?, ...]) as result` (7.3)
    *
    * @param jdbcSql
    *   sql text with JDBC escapes
    * @param stdStrings
    *   if backslash in single quotes should be regular character or escape one
    * @param serverVersion
    *   server version
    * @param escapeSyntaxCallMode
    *   mode specifying whether JDBC escape call syntax is transformed into a
    *   CALL/SELECT statement
    * @return
    *   SQL in appropriate for given server format
    * @throws SQLException
    *   if given SQL is malformed
    */
  @throws[SQLException]
  def modifyJdbcCall(
      jdbcSql: String,
      stdStrings: Boolean,
      serverVersion: Int,
      escapeSyntaxCallMode: EscapeSyntaxCallMode
  ): JdbcCallParseInfo = boundary {
    // Mini-parser for JDBC function-call syntax (only)
    // Upstream note: Merge with escape processing (and parameter parsing?) so we only parse each query once.
    // RE: frequently used statements are cached (see {@link org.postgresql.jdbc.PgConnection#borrowQuery}), so this "merge" is not that important.
    var sql: String = jdbcSql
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
      val ch: Char = jdbcSql.charAt(i)

      state match {
        case 1 => // Looking for { at start of query
          if (ch == '{') {
            i += 1
            state += 1
          } else if (Character.isWhitespace(ch)) {
            i += 1
          } else {
            // Not function-call syntax. Skip the rest of the string.
            i = len
          }

        case 2 => // After {, looking for ? or =, skipping whitespace
          if (ch == '?') {
            isFunction = true // { ? = call ... }  -- function with one out parameter
            outParamBeforeFunc = isFunction
            i += 1
            state += 1
          } else if (ch == 'c' || ch == 'C') { // { call ... }      -- proc with no out parameters
            state += 3 // Don't increase 'i'
          } else if (Character.isWhitespace(ch)) {
            i += 1
          } else {
            // "{ foo ...", doesn't make sense, complain.
            syntaxError = true
          }

        case 3 => // Looking for = after ?, skipping whitespace
          if (ch == '=') {
            i += 1
            state += 1
          } else if (Character.isWhitespace(ch)) {
            i += 1
          } else {
            syntaxError = true
          }

        case 4 => // Looking for 'call' after '? =' skipping whitespace
          if (ch == 'c' || ch == 'C') {
            state += 1 // Don't increase 'i'.
          } else if (Character.isWhitespace(ch)) {
            i += 1
          } else {
            syntaxError = true
          }

        case 5 => // Should be at 'call ' either at start of string or after ?=
          if (
            (ch == 'c' || ch == 'C') && i + 4 <= len && "call"
              .equalsIgnoreCase(jdbcSql.substring(i, i + 4))
          ) {
            isFunction = true
            i += 4
            state += 1
          } else if (Character.isWhitespace(ch)) {
            i += 1
          } else {
            syntaxError = true
          }

        case 6 => // Looking for whitespace char after 'call'
          if (Character.isWhitespace(ch)) {
            // Ok, we found the start of the real call.
            i += 1
            state += 1
            startIndex = i
          } else {
            syntaxError = true
          }

        case 7 => // In "body" of the query (after "{ [? =] call ")
          if (ch == '\'') {
            inQuotes = !inQuotes
            i += 1
          } else if (inQuotes && ch == '\\' && !stdStrings) {
            // Backslash in string constant, skip next character.
            i += 2
          } else if (!inQuotes && ch == '{') {
            inEscape = !inEscape
            i += 1
          } else if (!inQuotes && ch == '}') {
            if (!inEscape) {
              // Should be end of string.
              endIndex = i
              i += 1
              state += 1
            } else {
              inEscape = false
            }
          } else if (!inQuotes && ch == ';') {
            syntaxError = true
          } else {
            // Everything else is ok.
            i += 1
          }

        case 8 => // At trailing end of query, eating whitespace
          if (Character.isWhitespace(ch)) {
            i += 1
          } else {
            syntaxError = true
          }

        case _ =>
          throw new IllegalStateException("somehow got into bad state " + state)
      }
    }

    // We can only legally end in a couple of states here.
    if (i == len && !syntaxError) {
      if (state == 1) {
        // Not an escaped syntax.

        // Detect PostgreSQL native CALL.
        // (OUT parameter registration, needed for stored procedures with INOUT arguments, will fail without this)
        i = 0
        while (i < len && Character.isWhitespace(jdbcSql.charAt(i))) {
          i += 1 // skip any preceding whitespace
        }
        if (i < len - 5) { // 5 == length of "call" + 1 whitespace
          // Check for CALL followed by whitespace
          val ch: Char = jdbcSql.charAt(i)
          if (
            (ch == 'c' || ch == 'C') && "call".equalsIgnoreCase(jdbcSql.substring(i, i + 4)) &&
            Character.isWhitespace(jdbcSql.charAt(i + 4))
          ) {
            isFunction = true
          }
        }
        break(new JdbcCallParseInfo(sql, isFunction))
      }
      if (state != 8) {
        syntaxError = true // Ran out of query while still parsing
      }
    }

    if (syntaxError) {
      throw new PSQLException(
        GT.tr(
          "Malformed function or procedure escape syntax at offset {0}.",
          Integer.valueOf(i)
        ),
        PSQLState.STATEMENT_NOT_ALLOWED_IN_FUNCTION_CALL
      )
    }

    var prefix: String = null
    var suffix: String = null
    if (
      escapeSyntaxCallMode == EscapeSyntaxCallMode.SELECT || serverVersion < 110000 ||
      (outParamBeforeFunc && escapeSyntaxCallMode == EscapeSyntaxCallMode.CALL_IF_NO_RETURN)
    ) {
      prefix = "select * from "
      suffix = " as result"
    } else {
      prefix = "call "
      suffix = ""
    }

    val s: String = jdbcSql.substring(startIndex, endIndex)
    val prefixLength: Int = prefix.length()
    val sb = new StringBuilder(prefixLength + jdbcSql.length() + suffix.length() + 10)
    sb.append(prefix)
    sb.append(s)

    val opening: Int = s.indexOf('(') + 1
    if (opening == 0) {
      // here the function call has no parameters declaration eg : "{ ? = call pack_getValue}"
      sb.append(if (outParamBeforeFunc) "(?)" else "()")
    } else if (outParamBeforeFunc) {
      // move the single out parameter into the function call
      // so that it can be treated like all other parameters
      var needComma = false

      // the following loop will check if the function call has parameters
      // eg "{ ? = call pack_getValue(?) }" vs "{ ? = call pack_getValue() }
      // Scala Native: a loop flag, not a boundary nested in the method's (see escapeFunctionArguments)
      var j = opening + prefixLength
      var scanning = true
      while (scanning && j < sb.length()) {
        val c: Char = sb.charAt(j)
        if (c == ')') {
          scanning = false
        } else if (!Character.isWhitespace(c)) {
          needComma = true
          scanning = false
        } else {
          j += 1
        }
      }

      // insert the return parameter as the first parameter of the function call
      if (needComma) {
        sb.insert(opening + prefixLength, "?,")
      } else {
        sb.insert(opening + prefixLength, "?")
      }
    }

    if (!suffix.isEmpty()) {
      sql = sb.append(suffix).toString()
    } else {
      sql = sb.toString()
    }
    new JdbcCallParseInfo(sql, isFunction)
  }

  /** Filter the SQL string of Java SQL Escape clauses.
    *
    * Currently implemented Escape clauses are those mentioned in 11.3 in the
    * specification. Basically we look through the sql string for {d xxx}, {t
    * xxx}, {ts xxx}, {oj xxx} or {fn xxx} in non-string sql code. When we find
    * them, we just strip the escape part leaving only the xxx part. So,
    * something like "select * from x where d={d '2001-10-09'}" would return
    * "select * from x where d= '2001-10-09'".
    *
    * @param sql
    *   the original query text
    * @param replaceProcessingEnabled
    *   whether replace_processing_enabled is on
    * @param standardConformingStrings
    *   whether standard_conforming_strings is on
    * @return
    *   PostgreSQL-compatible SQL
    * @throws SQLException
    *   if given SQL is wrong
    */
  @throws[SQLException]
  def replaceProcessing(
      sql: String,
      replaceProcessingEnabled: Boolean,
      standardConformingStrings: Boolean
  ): String = {
    if (replaceProcessingEnabled) {
      // Since escape codes can only appear in SQL CODE, we keep track
      // of if we enter a string or not.
      val len: Int = sql.length()
      val chars: Array[Char] = sql.toCharArray()
      val newsql = new java.lang.StringBuilder(len)
      var i = 0
      while (i < len) {
        i = parseSql(chars, i, newsql, false, standardConformingStrings)
        // We need to loop here in case we encounter invalid
        // SQL, consider: SELECT a FROM t WHERE (1 > 0)) ORDER BY a
        // We can't ending replacing after the extra closing paren
        // because that changes a syntax error to a valid query
        // that isn't what the user specified.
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

  /** parse the given sql from index i, appending it to the given buffer until
    * we hit an unmatched right parentheses or end of string. When the
    * stopOnComma flag is set we also stop processing when a comma is found in
    * sql text that isn't inside nested parenthesis.
    *
    * @param sql
    *   the original query text
    * @param i
    *   starting position for replacing
    * @param newsql
    *   where to write the replaced output
    * @param stopOnComma
    *   should we stop after hitting the first comma in sql text?
    * @param stdStrings
    *   whether standard_conforming_strings is on
    * @return
    *   the position we stopped processing at
    * @throws SQLException
    *   if given SQL is wrong
    */
  @throws[SQLException]
  private def parseSql(
      sql: Array[Char],
      iArg: Int,
      newsql: java.lang.StringBuilder,
      stopOnComma: Boolean,
      stdStrings: Boolean
  ): Int = {
    var i = iArg
    var state: SqlParseState = SqlParseState.IN_SQLCODE
    val len: Int = sql.length
    var nestedParenthesis = 0
    var endOfNested = false

    // because of the ++i loop
    i -= 1
    while (!endOfNested && { i += 1; i < len }) {
      val c: Char = sql(i)

      boundary[Unit] { stateSwitch ?=>
        state match {
          case SqlParseState.IN_SQLCODE =>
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
              newsql.append(sql, i0, i - i0 + 1)
              break()(using stateSwitch)
            } else if (c == '\'') {
              // start of a string?
              val i0 = i
              i = parseSingleQuotes(sql, i, stdStrings)
              checkParsePosition(
                i,
                len,
                i0,
                sql,
                "Unterminated string literal started at position {0} in SQL {1}. Expected ' char"
              )
              newsql.append(sql, i0, i - i0 + 1)
              break()(using stateSwitch)
            } else if (c == '"') {
              // start of a identifier?
              val i0 = i
              i = parseDoubleQuotes(sql, i)
              checkParsePosition(
                i,
                len,
                i0,
                sql,
                "Unterminated identifier started at position {0} in SQL {1}. Expected \" char"
              )
              newsql.append(sql, i0, i - i0 + 1)
              break()(using stateSwitch)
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
              newsql.append(sql, i0, i - i0 + 1)
              break()(using stateSwitch)
            } else if (c == '-') {
              val i0 = i
              i = parseLineComment(sql, i)
              newsql.append(sql, i0, i - i0 + 1)
              break()(using stateSwitch)
            } else if (c == '(') { // begin nested sql
              nestedParenthesis += 1
            } else if (c == ')') { // end of nested sql
              nestedParenthesis -= 1
              if (nestedParenthesis < 0) {
                endOfNested = true
                break()(using stateSwitch)
              }
            } else if (stopOnComma && c == ',' && nestedParenthesis == 0) {
              endOfNested = true
              break()(using stateSwitch)
            } else if (c == '{') { // start of an escape code?
              if (i + 1 < len) {
                val availableStates: Array[SqlParseState] = SqlParseState.VALUES
                // skip first state, it's not a escape code state
                var j = 1
                while (j < availableStates.length) {
                  val availableState: SqlParseState = availableStates(j)
                  val matchedPosition: Int = availableState.getMatchedPosition(sql, i + 1)
                  if (matchedPosition != 0) {
                    i += matchedPosition
                    if (availableState.replacementKeyword != null) {
                      newsql.append(availableState.replacementKeyword)
                    }
                    state = availableState
                    break()(using stateSwitch)
                  }
                  j += 1
                }
              }
            }
            newsql.append(c)

          case SqlParseState.ESC_FUNCTION =>
            // extract function name
            i = escapeFunction(sql, i, newsql, stdStrings)
            state = SqlParseState.IN_SQLCODE // end of escaped function (or query)
          case SqlParseState.ESC_DATE | SqlParseState.ESC_TIME | SqlParseState.ESC_TIMESTAMP |
              SqlParseState.ESC_OUTERJOIN | SqlParseState.ESC_ESCAPECHAR =>
            if (c == '}') {
              state = SqlParseState.IN_SQLCODE // end of escape code.
            } else {
              newsql.append(c)
            }
        } // end switch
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
    if (i < len) {
      ()
    } else {
      throw new PSQLException(
        GT.tr(message, Integer.valueOf(i0), new String(sql)),
        PSQLState.SYNTAX_ERROR
      )
    }
  }

  @throws[SQLException]
  private def escapeFunction(
      sql: Array[Char],
      iArg: Int,
      newsql: java.lang.StringBuilder,
      stdStrings: Boolean
  ): Int = {
    var i = iArg
    var functionName: String = null
    val argPos: Int = findOpenParenthesis(sql, i)
    if (argPos < sql.length) {
      functionName = new String(sql, i, argPos - i).trim()
      // extract arguments
      i = argPos + 1 // we start the scan after the first (
      i = escapeFunctionArguments(newsql, functionName, sql, i, stdStrings)
    }
    // go to the end of the function copying anything found
    i += 1
    while (i < sql.length && sql(i) != '}') {
      newsql.append(sql(i))
      i += 1
    }
    i
  }

  /** Generate sql for escaped functions.
    *
    * @param newsql
    *   destination StringBuilder
    * @param functionName
    *   the escaped function name
    * @param sql
    *   input SQL text (containing arguments of a function call with possible
    *   JDBC escapes)
    * @param i
    *   position in the input SQL
    * @param stdStrings
    *   whether standard_conforming_strings is on
    * @return
    *   the right PostgreSQL sql
    * @throws SQLException
    *   if something goes wrong
    */
  @throws[SQLException]
  private def escapeFunctionArguments(
      newsql: java.lang.StringBuilder,
      functionName: String,
      sql: Array[Char],
      iArg: Int,
      stdStrings: Boolean
  ): Int = {
    var i = iArg
    // Maximum arity of functions in EscapedFunctions is 3
    val parsedArgs: List[CharSequence] = new ArrayList[CharSequence](3)
    // Scala Native: a flag and if/else, not boundary/break. With a boundary nested in another, every break
    // throws boundary.Break, and on Native each throw runs the system unwinder (several microseconds); this runs
    // once per `{fn ...}` escape (docs/benchmark-results/2026-11-21-cpu.md).
    var moreArgs = true
    while (moreArgs) {
      val arg = new java.lang.StringBuilder()
      val lastPos = i
      i = parseSql(sql, i, arg, true, stdStrings)
      if (i != lastPos) {
        parsedArgs.add(arg)
      }
      if (
        i >= sql.length || // should not happen
        sql(i) != ','
      ) {
        moreArgs = false
      } else {
        i += 1
      }
    }
    val method: EscapedFunctions2.FunctionHandler | Null =
      EscapedFunctions2.getFunction(functionName)
    if (method == null) {
      newsql.append(functionName)
      EscapedFunctions2.appendCall(newsql, "(", ",", ")", parsedArgs)
    } else {
      // pgjdbc invokes the handler reflectively (Method.invoke) and unwraps
      // InvocationTargetException; Scala Native has no reflection, so the handler
      // is called directly and its exceptions are translated the same way.
      try {
        method.nn(newsql, parsedArgs)
      } catch {
        case targetException: SQLException =>
          throw targetException
        case targetException: Throwable =>
          val message: String =
            if (targetException == null) "no message" else targetException.getMessage()
          throw new PSQLException(message, PSQLState.SYSTEM_ERROR)
      }
    }
    i
  }

  private val QUOTE_OR_ALPHABETIC_MARKER: Array[Char] = Array('\"', '0')
  private val QUOTE_OR_ALPHABETIC_MARKER_OR_PARENTHESIS: Array[Char] = Array('\"', '0', '(')
  private val SINGLE_QUOTE: Array[Char] = Array('\'')

  // Static variables for parsing SQL when replaceProcessing is true.
  private enum SqlParseState(
      escapeKeywordStr: String,
      private[Parser] val allowedValues: Array[Char],
      private[Parser] val replacementKeyword: String | Null
  ) {
    case IN_SQLCODE extends SqlParseState("", new Array[Char](0), null)
    case ESC_DATE extends SqlParseState("d", SINGLE_QUOTE, "DATE ")
    case ESC_TIME extends SqlParseState("t", SINGLE_QUOTE, "TIME ")

    case ESC_TIMESTAMP extends SqlParseState("ts", SINGLE_QUOTE, "TIMESTAMP ")
    case ESC_FUNCTION extends SqlParseState("fn", QUOTE_OR_ALPHABETIC_MARKER, null)
    case ESC_OUTERJOIN
        extends SqlParseState("oj", QUOTE_OR_ALPHABETIC_MARKER_OR_PARENTHESIS, null)
    case ESC_ESCAPECHAR extends SqlParseState("escape", SINGLE_QUOTE, "ESCAPE ")

    private[Parser] val escapeKeyword: Array[Char] = escapeKeywordStr.toCharArray()

    // Scala Native: index loops, not `for (c <- array) { ... break(...) }`. A `for` body is a closure, so a
    // `break` inside it throws `boundary.Break`, and on Native every throw runs the system unwinder: these
    // methods run for every `{` and every escape kind, and the closure form made `replaceProcessing` with JDBC
    // escapes about 300x slower than pgjdbc on the JVM (docs/benchmark-results/2026-11-21-cpu.md).
    private def startMatches(sql: Array[Char], posArg: Int): Boolean = boundary {
      var pos = posArg
      // check for the keyword
      var k = 0
      while (k < escapeKeyword.length) {
        val c = escapeKeyword(k)
        if (pos >= sql.length) {
          break(false)
        }
        val curr: Char = sql(pos)
        pos += 1
        if (curr != c && curr != Character.toUpperCase(c)) {
          break(false)
        }
        k += 1
      }
      pos < sql.length
    }

    private[Parser] def getMatchedPosition(sql: Array[Char], pos: Int): Int = boundary {
      // check for the keyword
      if (!startMatches(sql, pos)) {
        break(0)
      }

      var newPos: Int = pos + escapeKeyword.length

      // check for the beginning of the value
      var curr: Char = sql(newPos)
      // ignore any in-between whitespace
      while (curr == ' ') {
        newPos += 1
        if (newPos >= sql.length) {
          break(0)
        }
        curr = sql(newPos)
      }
      // Scala Native: an index loop, see startMatches
      var k = 0
      while (k < allowedValues.length) {
        val c = allowedValues(k)
        if (curr == c || (c == '0' && Character.isLetter(curr))) {
          break(newPos - pos)
        }
        k += 1
      }
      0
    }
  }

  private object SqlParseState {
    private[Parser] val VALUES: Array[SqlParseState] = values
  }
}
