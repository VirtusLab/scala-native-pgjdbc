/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.io.{InputStream, OutputStream}

trait Blob {
  def length(): Long
  def getBytes(pos: Long, length: Int): scala.Array[Byte]
  def getBinaryStream(): InputStream
  def getBinaryStream(pos: Long, length: Long): InputStream
  def position(pattern: scala.Array[Byte], start: Long): Long
  def position(pattern: Blob, start: Long): Long
  def setBytes(pos: Long, bytes: scala.Array[Byte]): Int
  def setBytes(pos: Long, bytes: scala.Array[Byte], offset: Int, len: Int): Int
  def setBinaryStream(pos: Long): OutputStream
  def truncate(len: Long): Unit
  def free(): Unit
}
