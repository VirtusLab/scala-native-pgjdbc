/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.ParameterMetaData of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
// Constants live in the companion object, since a Scala trait cannot declare static fields; code
// compiled against the JDK inlines them.
trait ParameterMetaData extends Wrapper {
  @throws[SQLException]
  def getParameterCount(): Int

  @throws[SQLException]
  def isNullable(param: Int): Int

  @throws[SQLException]
  def isSigned(param: Int): Boolean

  @throws[SQLException]
  def getPrecision(param: Int): Int

  @throws[SQLException]
  def getScale(param: Int): Int

  @throws[SQLException]
  def getParameterType(param: Int): Int

  @throws[SQLException]
  def getParameterTypeName(param: Int): String

  @throws[SQLException]
  def getParameterClassName(param: Int): String

  @throws[SQLException]
  def getParameterMode(param: Int): Int
}

object ParameterMetaData {
  final val parameterNoNulls = 0
  final val parameterNullable = 1
  final val parameterNullableUnknown = 2
  final val parameterModeUnknown = 0
  final val parameterModeIn = 1
  final val parameterModeInOut = 2
  final val parameterModeOut = 4
}
