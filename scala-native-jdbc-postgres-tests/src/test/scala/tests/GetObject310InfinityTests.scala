/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime

import org.postgresql.core.ServerVersion

import tests.BinaryMode

class GetObject310InfinityTests extends munit.FunSuite {

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class TestCase(
    binaryMode: BinaryMode,
    expression: String,
    pgType: String,
    klass: Class[?],
    expectedValue: Any
  ) {
    def name: String = s"getObject310Infinity [binaryMode=$binaryMode, expression=$expression, pgType=$pgType, klass=${klass.getSimpleName}]"
  }

  private def generateTestCases(): List[TestCase] = {
    val cases = List.newBuilder[TestCase]
    for {
      binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)
      expression <- List("-infinity", "infinity")
      pgType <- List("date", "timestamp", "timestamp with time zone")
      klass <- List(classOf[LocalDate], classOf[LocalDateTime], classOf[OffsetDateTime])
    } {
      if (klass == classOf[LocalDate] && pgType != "date") ()
      else if (klass == classOf[LocalDateTime] && !pgType.startsWith("timestamp")) ()
      else if (klass == classOf[OffsetDateTime] && !pgType.startsWith("timestamp")) ()
      else if (klass == classOf[LocalDateTime] && pgType == "timestamp with time zone") ()
      else {
        // pgjdbc reads the public static MIN/MAX field by name with klass.getField; Scala Native has no
        // field reflection, so the same constants are named directly.
        val isMin = expression.startsWith("-")
        val expected: AnyRef =
          if (klass == classOf[LocalDate]) (if (isMin) LocalDate.MIN else LocalDate.MAX)
          else if (klass == classOf[LocalDateTime]) (if (isMin) LocalDateTime.MIN else LocalDateTime.MAX)
          else if (klass == classOf[OffsetDateTime]) (if (isMin) OffsetDateTime.MIN else OffsetDateTime.MAX)
          else throw new IllegalStateException("No min/max field in " + klass)
        cases += TestCase(binaryMode, expression, pgType, klass, expected)
      }
    }
    cases.result()
  }

  private val testCases = generateTestCases()

  for (tc <- testCases) {
    val fixture = FunFixture[Connection](
      setup = { _ =>
        val props = tc.binaryMode.connProps
        val con = TestUtil.openDB(props)
        assume(
          tc.pgType != "date" || TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4),
          "PostgreSQL 8.3 does not support 'infinity' for 'date'"
        )
        con
      },
      teardown = { con =>
        TestUtil.closeDB(con)
      }
    )

    fixture.test(tc.name) { con =>
      val stmt = con.prepareStatement(s"select '${tc.expression}'::${tc.pgType}")
      try {
        val rs = stmt.executeQuery()
        try {
          rs.next()
          val res = rs.getObject(1, tc.klass)
          assertEquals(res, tc.expectedValue, s"For expression '${tc.expression}' with type ${tc.pgType} and class ${tc.klass.getSimpleName}")
        } finally {
          rs.close()
        }
      } finally {
        stmt.close()
      }
    }
  }
}
