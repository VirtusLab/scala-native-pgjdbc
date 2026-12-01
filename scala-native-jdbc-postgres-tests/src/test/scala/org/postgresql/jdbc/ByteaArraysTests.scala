/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.{Encoding, Oid}

import java.lang.reflect.Array as JArray

import tests.TestUtil

/** Ported from pgjdbc's org/postgresql/jdbc/ByteaArraysTest.java. */
class ByteaArraysTests extends AbstractArraysTest[Array[Array[Byte]]](ByteaArraysTests.data, true, Oid.BYTEA_ARRAY):

  override protected def assertArraysEquals(message: String, expected: Array[Array[Byte]], actual: Object): Unit =
    val expectedLength = JArray.getLength(expected)
    assertEquals(JArray.getLength(actual), expectedLength, message + " size")
    for i <- 0 until expectedLength do
      val a = JArray.get(actual, i).asInstanceOf[Array[Byte]]
      assert(
        java.util.Arrays.equals(expected(i), a),
        s"$message value at $i ==> expected: ${java.util.Arrays.toString(expected(i))} but was: ${java.util.Arrays.toString(a)}"
      )

  test("objectArrayWrapper") {
    val array: Array[Object] =
      Array(Array[Byte](0x1, 0x2, 0xff.toByte, 0x4), Array[Byte](0x5, 0x6, 0x7, 0xff.toByte))

    val copySupport = ArrayEncoding.getArrayEncoder(array)
    if !TestUtil.referenceArrayTypesErased then
      try
        copySupport.toArrayString(',', array)
        fail("byte[] in Object[] should not be supported")
      catch
        case e: UnsupportedOperationException =>
          assertEquals(e.getMessage, "byte[] nested inside Object[]")
    else
      // Scala Native: an Object[] holding byte[] elements is the same runtime class as a byte[][]
      // (TestUtil.NoTypedReferenceArrays), so the encoder is inferred from the elements: the bytea
      // array encoder, as for a byte[][] (docs/ARRAYS.md sections 6.2 and 6.7). pgjdbc's rejection
      // of the wrapper cannot be reproduced; check that the text form round-trips instead.
      val arrayString = copySupport.toArrayString(',', array)
      val pgArray = new PgArray(ByteaArraysTests.ENCODING_CONNECTION, Oid.BYTEA_ARRAY, arrayString)
      assertArraysEquals("", array.asInstanceOf[Array[Array[Byte]]], pgArray.getArray())
  }

object ByteaArraysTests:
  private val ENCODING_CONNECTION = new EncodingConnection(Encoding.getJVMEncoding("utf-8"))

  private def b(xs: Int*): Array[Byte] = xs.map(_.toByte).toArray

  private val data: Array[Array[Array[Array[Byte]]]] = Array(
    Array(
      Array(b(0x1, 0x23, 0xdf, 0x43), b(0x5, 0x6, 0x7, 0xff), null, b(0x9, 0x10, 0x11, 0x12)),
      Array(null, b(0x13, 0x14, 0x15, 0x16), b(0x17, 0x18, 0xff, 0x20), b(0x1, 0x2, 0xff, 0x4f)),
      Array(b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4))
    ),
    Array(
      Array(b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xfe, 0x4)),
      Array(b(0x1, 0x2, 0xcd, 0x4), b(0x1, 0x73, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4)),
      Array(b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xfe, 0x10), b(0x1, 0x2, 0xff, 0x4), b(0x1, 0x2, 0xff, 0x4))
    )
  )
