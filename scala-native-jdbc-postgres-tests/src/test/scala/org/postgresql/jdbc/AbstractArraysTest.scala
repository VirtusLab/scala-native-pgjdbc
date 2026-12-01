/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.{BaseConnection, Encoding}

import java.lang.reflect.Array as JArray

/** Ported from pgjdbc's org/postgresql/jdbc/AbstractArraysTest.java.
  *
  * Abstract base of the typed `*ArraysTests` suites. Its file name does not end in `Tests.scala`, so
  * the Native slice gating (native-enabled-suites.txt) always compiles it.
  *
  * Scala Native: reference arrays carry no element type (tests.TestUtil.NoTypedReferenceArrays), so
  * `ArrayEncoding.getArrayEncoder` infers the element class from the elements (docs/ARRAYS.md
  * section 6). The tests below hold unchanged on both platforms: the `Object[]` copies infer the same
  * class as the typed arrays they copy (docs/ARRAYS.md section 7).
  *
  * @param testData
  *   3 dimensional array to use for testing.
  * @param binarySupported
  *   Indicates if binary support is expected for the type.
  */
abstract class AbstractArraysTest[A <: AnyRef](
    testData: Array[Array[A]],
    binarySupported: Boolean,
    arrayTypeOid: Int
) extends munit.FunSuite:

  import AbstractArraysTest.ENCODING_CONNECTION

  protected def assertArraysEquals(message: String, expected: A, actual: Object): Unit =
    val expectedLength = JArray.getLength(expected)
    assertEquals(JArray.getLength(actual), expectedLength, message + " size")
    for i <- 0 until expectedLength do
      val e = JArray.get(expected, i)
      val a = JArray.get(actual, i)
      // java.util.Objects.equals, as JUnit's assertEquals(Object, Object): Scala's == would treat an
      // Integer and a Long of the same value as equal.
      assert(java.util.Objects.equals(e, a), s"$message value at $i ==> expected: <$e> but was: <$a>")

  test("binary") {
    val data: A = testData(0)(0)

    val support = ArrayEncoding.getArrayEncoder(data)

    val defaultArrayTypeOid = support.getDefaultArrayTypeOid()

    assertEquals(support.supportBinaryRepresentation(defaultArrayTypeOid), binarySupported)

    if binarySupported then
      val pgArray = new PgArray(
        ENCODING_CONNECTION,
        defaultArrayTypeOid,
        support.toBinaryRepresentation(ENCODING_CONNECTION, data, defaultArrayTypeOid)
      )

      val actual = pgArray.getArray()

      assertArraysEquals("", data, actual)
  }

  test("string") {
    val data: A = testData(0)(0)

    val support = ArrayEncoding.getArrayEncoder(data)

    val arrayString = support.toArrayString(',', data)

    val pgArray = new PgArray(ENCODING_CONNECTION, arrayTypeOid, arrayString)

    val actual = pgArray.getArray()

    assertArraysEquals("", data, actual)
  }

  test("test2dBinary") {
    val data: Array[A] = testData(0)

    val support = ArrayEncoding.getArrayEncoder(data)

    val defaultArrayTypeOid = support.getDefaultArrayTypeOid()

    assertEquals(support.supportBinaryRepresentation(defaultArrayTypeOid), binarySupported)

    if binarySupported then
      val pgArray = new PgArray(
        ENCODING_CONNECTION,
        support.getDefaultArrayTypeOid(),
        support.toBinaryRepresentation(ENCODING_CONNECTION, data, defaultArrayTypeOid)
      )

      val actual = pgArray.getArray().asInstanceOf[Array[Object]]

      assertEquals(actual.length, data.length)

      for i <- data.indices do assertArraysEquals("array at position " + i, data(i), actual(i))
  }

  test("test2dString") {
    val data: Array[A] = testData(0)

    val support = ArrayEncoding.getArrayEncoder(data)

    val arrayString = support.toArrayString(',', data)

    val pgArray = new PgArray(ENCODING_CONNECTION, arrayTypeOid, arrayString)

    val actual = pgArray.getArray().asInstanceOf[Array[Object]]

    assertEquals(actual.length, data.length)

    for i <- data.indices do assertArraysEquals("array at position " + i, data(i), actual(i))
  }

  test("test3dBinary") {
    val support = ArrayEncoding.getArrayEncoder(testData)

    val defaultArrayTypeOid = support.getDefaultArrayTypeOid()

    assertEquals(support.supportBinaryRepresentation(defaultArrayTypeOid), binarySupported)

    if binarySupported then
      val pgArray = new PgArray(
        ENCODING_CONNECTION,
        support.getDefaultArrayTypeOid(),
        support.toBinaryRepresentation(ENCODING_CONNECTION, testData, defaultArrayTypeOid)
      )

      val actual = pgArray.getArray().asInstanceOf[Array[Array[Object]]]

      assertEquals(actual.length, testData.length)

      for i <- testData.indices do
        assertEquals(actual(i).length, testData(i).length, "array length at " + i)
        for j <- testData(i).indices do
          assertArraysEquals("array at " + i + ',' + j, testData(i)(j), actual(i)(j))
  }

  test("test3dString") {
    val support = ArrayEncoding.getArrayEncoder(testData)

    val arrayString = support.toArrayString(',', testData)

    val pgArray = new PgArray(ENCODING_CONNECTION, arrayTypeOid, arrayString)

    val actual = pgArray.getArray().asInstanceOf[Array[Array[Object]]]

    assertEquals(actual.length, testData.length)

    for i <- testData.indices do
      assertEquals(actual(i).length, testData(i).length, "array length at " + i)
      for j <- testData(i).indices do
        assertArraysEquals("array at " + i + ',' + j, testData(i)(j), actual(i)(j))
  }

  test("objectArrayCopy") {
    val copy = new Array[Object](testData.length)
    for i <- testData.indices do copy(i) = testData(i)

    val support = ArrayEncoding.getArrayEncoder(testData)
    val arrayString = support.toArrayString(',', testData)

    val copySupport = ArrayEncoding.getArrayEncoder(copy)
    val actual = copySupport.toArrayString(',', copy)

    assertEquals(actual, arrayString)
  }

  test("object2dArrayCopy") {
    val copy = new Array[Array[Object]](testData.length)
    for i <- testData.indices do copy(i) = testData(i).asInstanceOf[Array[Object]]

    val support = ArrayEncoding.getArrayEncoder(testData)
    val arrayString = support.toArrayString(',', testData)

    val copySupport = ArrayEncoding.getArrayEncoder(copy)
    val actual = copySupport.toArrayString(',', copy)

    assertEquals(actual, arrayString)
  }

  test("object3dArrayCopy") {
    val source = JArray.newInstance(testData.getClass, 2).asInstanceOf[Array[Array[Array[A]]]]
    source(0) = testData
    source(1) = testData
    val copy: Array[Array[Array[Object]]] = Array(
      testData.asInstanceOf[Array[Array[Object]]],
      testData.asInstanceOf[Array[Array[Object]]]
    )

    val support = ArrayEncoding.getArrayEncoder(source)
    val arrayString = support.toArrayString(',', source)

    val copySupport = ArrayEncoding.getArrayEncoder(copy)
    val actual = copySupport.toArrayString(',', copy)

    assertEquals(actual, arrayString)
  }

object AbstractArraysTest:
  private val ENCODING_CONNECTION: BaseConnection = new EncodingConnection(Encoding.getJVMEncoding("utf-8"))
