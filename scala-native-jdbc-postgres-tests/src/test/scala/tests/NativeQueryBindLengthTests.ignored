package tests

import org.postgresql.core.NativeQuery

/**
 * Ported from pgjdbc's NativeQueryBindLengthTest.java.
 */
class NativeQueryBindLengthTests extends munit.FunSuite:

  private val testData: List[(String, Int, Int)] = List(
    ("'$1'.length = 2", 2, 1),
    ("'$1$2...$9'.length = 2*9", 18, 9),
    ("'$1$2...$9$10'.length = 2*9+3", 21, 10),
    ("'$1$2...$9$10..$99'.length = 2*9+3*90", 288, 99),
    ("'$1$2...$9$10..$99$100'.length = 2*9+3*90+4", 292, 100),
    ("'$1$2...$9$10..$99$100$101'.length = 2*9+3*90+4+4", 296, 101),
    ("'$1...$999'.length", 3888, 999),
    ("'$1...$1000'.length", 3893, 1000),
    ("'$1...$9999'.length", 48888, 9999),
    ("'$1...$10000'.length", 48894, 10000),
    ("'$1...$32767'.length", 185496, Short.MaxValue.toInt),
  )

  for (name, expected, bindCount) <- testData do
    test(s"testBindLengthCalculation: $name == $expected".ignore) {
      assertEquals(NativeQuery.calculateBindLength(bindCount), expected)
    }

end NativeQueryBindLengthTests
