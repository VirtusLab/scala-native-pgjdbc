/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*

/** Ported from pgjdbc's jdbc2/QuotationTest.java. */
class QuotationTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  private enum QuoteStyle(val quote: String):
    case SIMPLE extends QuoteStyle("'")
    case DOLLAR_NOTAG extends QuoteStyle("$$")
    case DOLLAR_A extends QuoteStyle("$a$")
    case DOLLAR_DEF extends QuoteStyle("$DEF$")
    case SMILING_FACE extends QuoteStyle("$o\u203fo$")

    override def toString: String = quote

  private case class TestCase(quoteStyle: QuoteStyle, expected: String, expr: String)

  private def generateTestData(): Seq[TestCase] =
    val prefixes = Seq(
      "",
      "/*\n$\n*//* ? *//*{fn *//* now} */",
      "-- $\n",
      "--\n/* $ */"
    )

    val garbageValues = scala.collection.mutable.ArrayBuffer[String]()
    garbageValues += "{fn now}"
    garbageValues += "{extract}"
    garbageValues += "{select}"
    garbageValues += "?select"
    garbageValues += "select?"
    garbageValues += "??select"
    garbageValues += "}{"
    garbageValues += "{"
    garbageValues += "}"
    garbageValues += "--"
    garbageValues += "/*"
    garbageValues += "*/"
    for qs <- QuoteStyle.values do
      garbageValues += qs.toString
    for ch <- 'a' to 'z' do
      garbageValues += ch.toString

    val ids = scala.collection.mutable.ArrayBuffer[TestCase]()

    for quoteStyle <- QuoteStyle.values do
      for garbage <- garbageValues do
        var unquoted = garbage
        var i = 0
        var continue_ = true
        while i < 3 && continue_ do
          var quoted = unquoted
          if quoteStyle == QuoteStyle.SIMPLE then
            quoted = quoted.replace("'", "''")
          quoted = quoteStyle.toString + quoted + quoteStyle.toString
          if quoted.endsWith("$$$") && quoteStyle == QuoteStyle.DOLLAR_NOTAG then
            // $$$a$$$ is parsed like $$ $a $$ $ -> thus we skip this test
            () // skip, but continue loop
          else if quoteStyle != QuoteStyle.SIMPLE && garbage == quoteStyle.toString then
            // $a$$a$$a$ is not valid
            () // skip
          else
            val expected = unquoted
            for p <- prefixes do
              ids += TestCase(quoteStyle, expected, p + quoted)
          end if

          if unquoted.length == 1 then
            val ch = unquoted.charAt(0)
            if ch >= 'a' && ch <= 'z' then
              continue_ = false
          if continue_ then
            unquoted += garbage
          i += 1
        end while

    ids.toSeq

  private val testData = generateTestData()

  for binaryMode <- BinaryMode.values do
    val conn = FunFixture[Connection](
      setup = _ => TestUtil.openDB(binaryMode.connProps),
      teardown = c => TestUtil.closeDB(c)
    )

    // --- quotedString ---
    conn.test(s"quotedString - all quotation styles parse correctly (${binaryMode})") { con =>
      var passed = 0
      var errors = 0
      for tc <- testData do
        val ps = con.prepareStatement("select " + tc.expr)
        try
          val rs = ps.executeQuery()
          rs.next()
          val v = rs.getString(1)
          assertEquals(v, tc.expected, s"Failed for expr: ${tc.expr}")
          passed += 1
          rs.close()
          ps.close()
        catch
          case e: SQLException =>
            errors += 1
            TestUtil.closeQuietly(ps)
      // Not in pgjdbc, which ignores every SQLException: at least one expression must be accepted
      assert(passed > 0, s"No test cases passed (errors: $errors)")
    }

    // --- bindInTheMiddle ---
    conn.test(s"bindInTheMiddle - bind parameters work with quoted strings (${binaryMode})") { con =>
      var passed = 0
      var errors = 0
      for tc <- testData do
        val ps = con.prepareStatement("select " + tc.expr + ", ?, " + tc.expr)
        try
          ps.setInt(1, 42)
          val rs = ps.executeQuery()
          rs.next()
          val val1 = rs.getString(1)
          val val3 = rs.getString(3)
          assertEquals(val1, tc.expected, s"Column 1 failed for expr: ${tc.expr}")
          assertEquals(val3, tc.expected, s"Column 3 failed for expr: ${tc.expr}")
          passed += 1
          rs.close()
          ps.close()
        catch
          case e: SQLException =>
            errors += 1
            TestUtil.closeQuietly(ps)
      // Not in pgjdbc, see quotedString
      assert(passed > 0, s"No test cases passed (errors: $errors)")
    }
