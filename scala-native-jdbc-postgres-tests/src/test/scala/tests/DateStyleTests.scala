/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import org.postgresql.util.PSQLState

/**
 * Ported from pgjdbc's DateStyleTest.java.
 *
 * Parameterized across DateStyle values. Tests that ISO-based date styles
 * are accepted and non-ISO styles (e.g. PostgreSQL) result in CONNECTION_FAILURE.
 */
class DateStyleTests extends BaseTest:

  private val data: List[(String, Boolean)] = List(
    ("iso, mdy", true),
    ("ISO", true),
    ("ISO,ymd", true),
    ("PostgreSQL", false)
  )

  for (dateStyle, shouldPass) <- data do
    conn.test(s"connect (DateStyle=$dateStyle, shouldPass=$shouldPass)") { c =>
      val st = c.createStatement()
      try
        st.execute(s"set DateStyle='$dateStyle'")
        if !shouldPass then
          fail(s"Set DateStyle=$dateStyle should not be allowed")
      catch
        case e: SQLException =>
          if shouldPass then
            throw new IllegalStateException(
              s"Set DateStyle=$dateStyle should be fine, however received ${e.getMessage}", e
            )
          if !PSQLState.CONNECTION_FAILURE.getState().equals(e.getSQLState()) then
            throw new IllegalStateException(
              s"Set DateStyle=$dateStyle should result in CONNECTION_FAILURE error, however received ${e.getMessage}", e
            )
      finally
        TestUtil.closeQuietly(st)
    }
