package tests

import java.sql.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime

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
        val fieldName = if (expression.startsWith("-")) "MIN" else "MAX"
        val field = klass.getField(fieldName)
        val expected = field.get(null)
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
        TestUtil.openDB(props)
      },
      teardown = { con =>
        TestUtil.closeDB(con)
      }
    )

    fixture.test(tc.name.ignore) { con =>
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
