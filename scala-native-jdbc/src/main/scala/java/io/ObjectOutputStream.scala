/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.io

/** Scala Native: javalib (0.5.12) has no Java object serialization. This stub links, delegates
  * the plain `OutputStream` methods, and throws on the serialization methods (decided in PLAN.md
  * 2.3: serialization is not emulated).
  */
class ObjectOutputStream(out: OutputStream) extends OutputStream {
  @throws[IOException]
  final def writeObject(obj: AnyRef): Unit =
    throw new UnsupportedOperationException(
      "Object serialization not supported on Scala Native"
    )

  @throws[IOException]
  def writeBoolean(v: Boolean): Unit =
    throw new UnsupportedOperationException(
      "Object serialization not supported on Scala Native"
    )

  override def write(b: Int): Unit = out.write(b)
  override def write(b: scala.Array[Byte]): Unit = out.write(b)
  override def write(b: scala.Array[Byte], off: Int, len: Int): Unit =
    out.write(b, off, len)
  override def flush(): Unit = out.flush()
  override def close(): Unit = out.close()
}
