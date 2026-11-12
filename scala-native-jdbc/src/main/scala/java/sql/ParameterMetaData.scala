package java.sql

trait ParameterMetaData extends Wrapper {
  def getParameterCount(): Int
  def isNullable(param: Int): Int
  def isSigned(param: Int): Boolean
  def getPrecision(param: Int): Int
  def getScale(param: Int): Int
  def getParameterType(param: Int): Int
  def getParameterTypeName(param: Int): String
  def getParameterClassName(param: Int): String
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
