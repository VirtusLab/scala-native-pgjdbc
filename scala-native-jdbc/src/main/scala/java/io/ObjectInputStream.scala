/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.io

/** Scala Native: javalib (0.5.12) has no Java object serialization. This is the reading
  * counterpart of the core module's `ObjectOutputStream` stub: it links, delegates the plain
  * `InputStream` methods, and throws on `readObject`, which would need runtime reflection, class
  * descriptors and `serialVersionUID` (decided in PLAN.md 2.3: serialization is not emulated).
  */
class ObjectInputStream(in: InputStream) extends InputStream {
  @throws[IOException]
  @throws[ClassNotFoundException]
  final def readObject(): AnyRef =
    throw new UnsupportedOperationException(
      "Object serialization not supported on Scala Native"
    )

  @throws[IOException]
  def readBoolean(): Boolean =
    throw new UnsupportedOperationException(
      "Object serialization not supported on Scala Native"
    )

  override def read(): Int = in.read()
  override def read(b: scala.Array[Byte], off: Int, len: Int): Int =
    in.read(b, off, len)
  override def available(): Int = in.available()
  override def close(): Unit = in.close()
}
