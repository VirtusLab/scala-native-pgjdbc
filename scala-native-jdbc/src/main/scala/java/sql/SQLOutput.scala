/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.SQLOutput of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait SQLOutput {
  @throws[SQLException]
  def writeString(x: String): Unit

  @throws[SQLException]
  def writeBoolean(x: Boolean): Unit

  @throws[SQLException]
  def writeByte(x: Byte): Unit

  @throws[SQLException]
  def writeShort(x: Short): Unit

  @throws[SQLException]
  def writeInt(x: Int): Unit

  @throws[SQLException]
  def writeLong(x: Long): Unit

  @throws[SQLException]
  def writeFloat(x: Float): Unit

  @throws[SQLException]
  def writeDouble(x: Double): Unit

  @throws[SQLException]
  def writeBigDecimal(x: java.math.BigDecimal): Unit

  @throws[SQLException]
  def writeBytes(x: scala.Array[Byte]): Unit

  @throws[SQLException]
  def writeDate(x: java.sql.Date): Unit

  @throws[SQLException]
  def writeTime(x: java.sql.Time): Unit

  @throws[SQLException]
  def writeTimestamp(x: java.sql.Timestamp): Unit

  @throws[SQLException]
  def writeCharacterStream(x: java.io.Reader): Unit

  @throws[SQLException]
  def writeAsciiStream(x: java.io.InputStream): Unit

  @throws[SQLException]
  def writeBinaryStream(x: java.io.InputStream): Unit

  @throws[SQLException]
  def writeObject(x: SQLData): Unit

  @throws[SQLException]
  def writeRef(x: Ref): Unit

  @throws[SQLException]
  def writeBlob(x: Blob): Unit

  @throws[SQLException]
  def writeClob(x: Clob): Unit

  @throws[SQLException]
  def writeStruct(x: Struct): Unit

  @throws[SQLException]
  def writeArray(x: java.sql.Array): Unit

  @throws[SQLException]
  def writeURL(x: java.net.URL): Unit

  @throws[SQLException]
  def writeNString(x: String): Unit

  @throws[SQLException]
  def writeNClob(x: NClob): Unit

  @throws[SQLException]
  def writeRowId(x: RowId): Unit

  @throws[SQLException]
  def writeSQLXML(x: SQLXML): Unit

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[SQLException]
  def writeObject(x: Object, targetSqlType: SQLType): Unit =
    throw new SQLFeatureNotSupportedException("writeObject not implemented")
}
