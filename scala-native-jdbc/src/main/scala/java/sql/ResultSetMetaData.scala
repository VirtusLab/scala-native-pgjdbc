package java.sql

trait ResultSetMetaData extends Wrapper {
  def getColumnCount(): Int
  def isAutoIncrement(column: Int): Boolean
  def isCaseSensitive(column: Int): Boolean
  def isSearchable(column: Int): Boolean
  def isCurrency(column: Int): Boolean
  def isNullable(column: Int): Int
  def isSigned(column: Int): Boolean
  def getColumnDisplaySize(column: Int): Int
  def getColumnLabel(column: Int): String
  def getColumnName(column: Int): String
  def getSchemaName(column: Int): String
  def getPrecision(column: Int): Int
  def getScale(column: Int): Int
  def getTableName(column: Int): String
  def getCatalogName(column: Int): String
  def getColumnType(column: Int): Int
  def getColumnTypeName(column: Int): String
  def isReadOnly(column: Int): Boolean
  def isWritable(column: Int): Boolean
  def isDefinitelyWritable(column: Int): Boolean
  def getColumnClassName(column: Int): String
}

object ResultSetMetaData {
  final val columnNoNulls = 0
  final val columnNullable = 1
  final val columnNullableUnknown = 2
}
