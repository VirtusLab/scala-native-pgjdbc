package java.io

class ObjectOutputStream(out: OutputStream) extends OutputStream {
  def writeObject(obj: AnyRef): Unit =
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
