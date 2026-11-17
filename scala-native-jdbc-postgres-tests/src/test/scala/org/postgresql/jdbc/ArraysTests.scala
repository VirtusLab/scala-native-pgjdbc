package org.postgresql.jdbc

import org.postgresql.core.Oid
import org.postgresql.util.PSQLException

import java.math.BigDecimal
import java.sql.SQLFeatureNotSupportedException

/** Ported from pgjdbc's org/postgresql/jdbc/ArraysTest.java. */
class ArraysTests extends munit.FunSuite:

  test("nonArrayNotSupported") {
    intercept[PSQLException] {
      ArrayEncoding.getArrayEncoder("asdflkj")
    }
  }

  test("noByteArray") {
    intercept[PSQLException] {
      ArrayEncoding.getArrayEncoder(Array[Byte]())
    }
  }

  test("binaryNotSupported") {
    intercept[SQLFeatureNotSupportedException] {
      val support = ArrayEncoding.getArrayEncoder(new Array[BigDecimal](0))

      assert(!support.supportBinaryRepresentation(Oid.FLOAT8_ARRAY))

      support.toBinaryRepresentation(null, Array(BigDecimal.valueOf(3)), Oid.FLOAT8_ARRAY)
    }
  }
