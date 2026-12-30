/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.postgresql.jdbc

import org.postgresql.core.{Encoding, Oid}

import tests.TestUtil

/** Encoder selection for arrays whose element type the platform erases (Scala Native), at the level
  * of ArrayEncoding.getArrayEncoder (docs/ARRAYS.md sections 6.2-6.4). Not a pgjdbc port: the database
  * side of the same design is covered by tests.ArrayInferenceTests.
  *
  * On the JVM the expectations are pgjdbc's, which selects from the declared element class. On Scala
  * Native every reference array is an `Object[]` at runtime (TestUtil.NoTypedReferenceArrays), so the
  * element class is inferred from the elements: the least common superclass of the non-null leaves.
  */
class ArrayEncoderInferenceTests extends munit.FunSuite:

  private val connection = new EncodingConnection(Encoding.getJVMEncoding("utf-8"))

  /** OBJECT_ARRAY's default array type oid. */
  private val Unspecified = Oid.UNSPECIFIED

  private def oidOf(array: AnyRef): Int = ArrayEncoding.getArrayEncoder(array).getDefaultArrayTypeOid()

  test("typed arrays select the typed encoder on both platforms") {
    assertEquals(oidOf(Array[String]("a", "b")), Oid.VARCHAR_ARRAY)
    assertEquals(oidOf(Array[Integer](1, null)), Oid.INT4_ARRAY)
    assertEquals(oidOf(Array[java.lang.Long](1L)), Oid.INT8_ARRAY)
    assertEquals(oidOf(Array[Int](1, 2)), Oid.INT4_ARRAY)
    assertEquals(oidOf(Array(Array[Int](1, 2), Array[Int](3, 4))), Oid.INT4_ARRAY)
    assertEquals(oidOf(Array(Array[Integer](1, 2), null, Array[Integer](3, null))), Oid.INT4_ARRAY)
    assertEquals(oidOf(Array(Array(Array[String]("a")))), Oid.VARCHAR_ARRAY)
  }

  test("byte[][] selects the bytea encoder on both platforms") {
    val bytes: Array[Array[Byte]] = Array(Array[Byte](1, 0xff.toByte), null)
    val support = ArrayEncoding.getArrayEncoder(bytes)
    assertEquals(support.getDefaultArrayTypeOid(), Oid.BYTEA_ARRAY)
    assert(support.supportBinaryRepresentation(Oid.BYTEA_ARRAY))
    assertEquals(support.toArrayString(',', bytes), "{\"\\\\x01ff\",NULL}")
  }

  test("PgArray.toString() re-encodes a binary bytea[] on both platforms") {
    // PgArray.toString() of a binary array decodes it (readBinaryArray) and re-encodes the result
    // with ArrayEncoding.getArrayEncoder(...).toArrayString: on Scala Native the decoded byte[][] is
    // an Object[] of byte[] and must still select the bytea encoder (docs/ARRAYS.md 6.2).
    val bytes: Array[Array[Byte]] = Array(Array[Byte](1, 0xff.toByte), null)
    val bin = ArrayEncoding.getArrayEncoder(bytes).toBinaryRepresentation(connection, bytes, Oid.BYTEA_ARRAY)
    assertEquals(new PgArray(connection, Oid.BYTEA_ARRAY, bin).toString(), "{\"\\\\x01ff\",NULL}")
  }

  test("int[][] and Integer[][] use the 2-D binary encoder on both platforms") {
    val ints: Array[Array[Int]] = Array(Array(1, 2), Array(3, 4))
    val integers: Array[Array[Integer]] = Array(Array[Integer](1, 2), Array[Integer](3, null))
    def row(values: Integer*): Object = Array[Object](values*)
    for (arr, expected) <- List[(AnyRef, Array[Object])](
        (ints, Array[Object](row(1, 2), row(3, 4))),
        (integers, Array[Object](row(1, 2), row(3, null)))
      )
    do
      val support = ArrayEncoding.getArrayEncoder(arr)
      assertEquals(support.getDefaultArrayTypeOid(), Oid.INT4_ARRAY)
      assert(support.supportBinaryRepresentation(Oid.INT4_ARRAY))
      val bytes = support.toBinaryRepresentation(connection, arr, Oid.INT4_ARRAY)
      val decoded = new PgArray(connection, Oid.INT4_ARRAY, bytes).getArray().asInstanceOf[Array[Array[Integer]]]
      // Object.equals per leaf (as pgjdbc's assertArrayEquals), so a wrong boxed type fails
      assert(
        java.util.Arrays.deepEquals(decoded.asInstanceOf[Array[Object]], expected),
        java.util.Arrays.deepToString(decoded.asInstanceOf[Array[Object]])
      )
  }

  test("an Object[] of Strings selects the String encoder on Scala Native") {
    val objects: Array[Object] = Array("a", "b")
    if TestUtil.referenceArrayTypesErased then
      // Scala Native: indistinguishable from a String[]; inferred String (docs/ARRAYS.md 6.3).
      assertEquals(oidOf(objects), Oid.VARCHAR_ARRAY)
      assertEquals(
        ArrayEncoding.getArrayEncoder(objects).toArrayString(',', objects),
        ArrayEncoding.getArrayEncoder(Array[String]("a", "b")).toArrayString(',', Array[String]("a", "b"))
      )
    else assertEquals(oidOf(objects), Unspecified)
  }

  test("a Number[] of Integers selects the Integer encoder on Scala Native") {
    val numbers: Array[Number] = Array(Integer.valueOf(1), Integer.valueOf(2))
    assertEquals(oidOf(numbers), if TestUtil.referenceArrayTypesErased then Oid.INT4_ARRAY else Unspecified)
  }

  test("Integer and Long together select OBJECT_ARRAY (least common superclass Number)") {
    val mixed: Array[Number] = Array(Integer.valueOf(1), java.lang.Long.valueOf(2L))
    val support = ArrayEncoding.getArrayEncoder(mixed)
    assertEquals(support.getDefaultArrayTypeOid(), Unspecified)
    // No ClassCastException from a typed encoder: every leaf must match the inferred class.
    assertEquals(support.toArrayString(',', mixed), "{\"1\",\"2\"}")
  }

  test("a mixed Object[] selects OBJECT_ARRAY") {
    val mixed: Array[Object] = Array("a", Integer.valueOf(1))
    val support = ArrayEncoding.getArrayEncoder(mixed)
    assertEquals(support.getDefaultArrayTypeOid(), Unspecified)
    assertEquals(support.toArrayString(',', mixed), "{\"a\",\"1\"}")
  }

  test("arrays and non-arrays at one level select OBJECT_ARRAY") {
    val mixed: Array[Object] = Array("a", Array[String]("b"))
    assertEquals(oidOf(mixed), Unspecified)
  }

  test("an empty row does not hide the element type of the other rows") {
    val rows: Array[Array[String]] = Array(new Array[String](0), Array[String]("a"))
    assertEquals(oidOf(rows), Oid.VARCHAR_ARRAY)
  }

  test("arrays without a non-null element select OBJECT_ARRAY on Scala Native") {
    // pgjdbc on the JVM selects from the declared class; Scala Native has no element to infer from
    // and falls back to OBJECT_ARRAY, whose text form ({}, {NULL,...}) is the same as any typed
    // encoder's (docs/ARRAYS.md 6.4).
    val empty = new Array[String](0)
    val nulls = new Array[Integer](2)
    assertEquals(oidOf(empty), if TestUtil.referenceArrayTypesErased then Unspecified else Oid.VARCHAR_ARRAY)
    assertEquals(oidOf(nulls), if TestUtil.referenceArrayTypesErased then Unspecified else Oid.INT4_ARRAY)
    assertEquals(ArrayEncoding.getArrayEncoder(empty).toArrayString(',', empty), "{}")
    assertEquals(ArrayEncoding.getArrayEncoder(nulls).toArrayString(',', nulls), "{NULL,NULL}")
  }

  test("OBJECT_ARRAY keeps pgjdbc's text form for zero-element nested arrays") {
    // The '{}' normalisation of docs/ARRAYS.md 6.5 applies only where setObject binds the parameter;
    // the encoder's own text form stays 1:1 with pgjdbc.
    val nested = Array.ofDim[Object](1, 0)
    assertEquals(ArrayEncoding.getArrayEncoder(nested).toArrayString(',', nested), "{{}}")
  }
