/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

// Mirrors java.sql.DatabaseMetaData of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
// Constants live in the companion object, since a Scala trait cannot declare static fields; code
// compiled against the JDK inlines them.
trait DatabaseMetaData extends Wrapper {
  @throws[SQLException]
  def allProceduresAreCallable(): Boolean

  @throws[SQLException]
  def allTablesAreSelectable(): Boolean

  @throws[SQLException]
  def getURL(): String

  @throws[SQLException]
  def getUserName(): String

  @throws[SQLException]
  def isReadOnly(): Boolean

  @throws[SQLException]
  def nullsAreSortedHigh(): Boolean

  @throws[SQLException]
  def nullsAreSortedLow(): Boolean

  @throws[SQLException]
  def nullsAreSortedAtStart(): Boolean

  @throws[SQLException]
  def nullsAreSortedAtEnd(): Boolean

  @throws[SQLException]
  def getDatabaseProductName(): String

  @throws[SQLException]
  def getDatabaseProductVersion(): String

  @throws[SQLException]
  def getDriverName(): String

  @throws[SQLException]
  def getDriverVersion(): String

  def getDriverMajorVersion(): Int

  def getDriverMinorVersion(): Int

  @throws[SQLException]
  def usesLocalFiles(): Boolean

  @throws[SQLException]
  def usesLocalFilePerTable(): Boolean

  @throws[SQLException]
  def supportsMixedCaseIdentifiers(): Boolean

  @throws[SQLException]
  def storesUpperCaseIdentifiers(): Boolean

  @throws[SQLException]
  def storesLowerCaseIdentifiers(): Boolean

  @throws[SQLException]
  def storesMixedCaseIdentifiers(): Boolean

  @throws[SQLException]
  def supportsMixedCaseQuotedIdentifiers(): Boolean

  @throws[SQLException]
  def storesUpperCaseQuotedIdentifiers(): Boolean

  @throws[SQLException]
  def storesLowerCaseQuotedIdentifiers(): Boolean

  @throws[SQLException]
  def storesMixedCaseQuotedIdentifiers(): Boolean

  @throws[SQLException]
  def getIdentifierQuoteString(): String

  @throws[SQLException]
  def getSQLKeywords(): String

  @throws[SQLException]
  def getNumericFunctions(): String

  @throws[SQLException]
  def getStringFunctions(): String

  @throws[SQLException]
  def getSystemFunctions(): String

  @throws[SQLException]
  def getTimeDateFunctions(): String

  @throws[SQLException]
  def getSearchStringEscape(): String

  @throws[SQLException]
  def getExtraNameCharacters(): String

  @throws[SQLException]
  def supportsAlterTableWithAddColumn(): Boolean

  @throws[SQLException]
  def supportsAlterTableWithDropColumn(): Boolean

  @throws[SQLException]
  def supportsColumnAliasing(): Boolean

  @throws[SQLException]
  def nullPlusNonNullIsNull(): Boolean

  @throws[SQLException]
  def supportsConvert(): Boolean

  @throws[SQLException]
  def supportsConvert(fromType: Int, toType: Int): Boolean

  @throws[SQLException]
  def supportsTableCorrelationNames(): Boolean

  @throws[SQLException]
  def supportsDifferentTableCorrelationNames(): Boolean

  @throws[SQLException]
  def supportsExpressionsInOrderBy(): Boolean

  @throws[SQLException]
  def supportsOrderByUnrelated(): Boolean

  @throws[SQLException]
  def supportsGroupBy(): Boolean

  @throws[SQLException]
  def supportsGroupByUnrelated(): Boolean

  @throws[SQLException]
  def supportsGroupByBeyondSelect(): Boolean

  @throws[SQLException]
  def supportsLikeEscapeClause(): Boolean

  @throws[SQLException]
  def supportsMultipleResultSets(): Boolean

  @throws[SQLException]
  def supportsMultipleTransactions(): Boolean

  @throws[SQLException]
  def supportsNonNullableColumns(): Boolean

  @throws[SQLException]
  def supportsMinimumSQLGrammar(): Boolean

  @throws[SQLException]
  def supportsCoreSQLGrammar(): Boolean

  @throws[SQLException]
  def supportsExtendedSQLGrammar(): Boolean

  @throws[SQLException]
  def supportsANSI92EntryLevelSQL(): Boolean

  @throws[SQLException]
  def supportsANSI92IntermediateSQL(): Boolean

  @throws[SQLException]
  def supportsANSI92FullSQL(): Boolean

  @throws[SQLException]
  def supportsIntegrityEnhancementFacility(): Boolean

  @throws[SQLException]
  def supportsOuterJoins(): Boolean

  @throws[SQLException]
  def supportsFullOuterJoins(): Boolean

  @throws[SQLException]
  def supportsLimitedOuterJoins(): Boolean

  @throws[SQLException]
  def getSchemaTerm(): String

  @throws[SQLException]
  def getProcedureTerm(): String

  @throws[SQLException]
  def getCatalogTerm(): String

  @throws[SQLException]
  def isCatalogAtStart(): Boolean

  @throws[SQLException]
  def getCatalogSeparator(): String

  @throws[SQLException]
  def supportsSchemasInDataManipulation(): Boolean

  @throws[SQLException]
  def supportsSchemasInProcedureCalls(): Boolean

  @throws[SQLException]
  def supportsSchemasInTableDefinitions(): Boolean

  @throws[SQLException]
  def supportsSchemasInIndexDefinitions(): Boolean

  @throws[SQLException]
  def supportsSchemasInPrivilegeDefinitions(): Boolean

  @throws[SQLException]
  def supportsCatalogsInDataManipulation(): Boolean

  @throws[SQLException]
  def supportsCatalogsInProcedureCalls(): Boolean

  @throws[SQLException]
  def supportsCatalogsInTableDefinitions(): Boolean

  @throws[SQLException]
  def supportsCatalogsInIndexDefinitions(): Boolean

  @throws[SQLException]
  def supportsCatalogsInPrivilegeDefinitions(): Boolean

  @throws[SQLException]
  def supportsPositionedDelete(): Boolean

  @throws[SQLException]
  def supportsPositionedUpdate(): Boolean

  @throws[SQLException]
  def supportsSelectForUpdate(): Boolean

  @throws[SQLException]
  def supportsStoredProcedures(): Boolean

  @throws[SQLException]
  def supportsSubqueriesInComparisons(): Boolean

  @throws[SQLException]
  def supportsSubqueriesInExists(): Boolean

  @throws[SQLException]
  def supportsSubqueriesInIns(): Boolean

  @throws[SQLException]
  def supportsSubqueriesInQuantifieds(): Boolean

  @throws[SQLException]
  def supportsCorrelatedSubqueries(): Boolean

  @throws[SQLException]
  def supportsUnion(): Boolean

  @throws[SQLException]
  def supportsUnionAll(): Boolean

  @throws[SQLException]
  def supportsOpenCursorsAcrossCommit(): Boolean

  @throws[SQLException]
  def supportsOpenCursorsAcrossRollback(): Boolean

  @throws[SQLException]
  def supportsOpenStatementsAcrossCommit(): Boolean

  @throws[SQLException]
  def supportsOpenStatementsAcrossRollback(): Boolean

  @throws[SQLException]
  def getMaxBinaryLiteralLength(): Int

  @throws[SQLException]
  def getMaxCharLiteralLength(): Int

  @throws[SQLException]
  def getMaxColumnNameLength(): Int

  @throws[SQLException]
  def getMaxColumnsInGroupBy(): Int

  @throws[SQLException]
  def getMaxColumnsInIndex(): Int

  @throws[SQLException]
  def getMaxColumnsInOrderBy(): Int

  @throws[SQLException]
  def getMaxColumnsInSelect(): Int

  @throws[SQLException]
  def getMaxColumnsInTable(): Int

  @throws[SQLException]
  def getMaxConnections(): Int

  @throws[SQLException]
  def getMaxCursorNameLength(): Int

  @throws[SQLException]
  def getMaxIndexLength(): Int

  @throws[SQLException]
  def getMaxSchemaNameLength(): Int

  @throws[SQLException]
  def getMaxProcedureNameLength(): Int

  @throws[SQLException]
  def getMaxCatalogNameLength(): Int

  @throws[SQLException]
  def getMaxRowSize(): Int

  @throws[SQLException]
  def doesMaxRowSizeIncludeBlobs(): Boolean

  @throws[SQLException]
  def getMaxStatementLength(): Int

  @throws[SQLException]
  def getMaxStatements(): Int

  @throws[SQLException]
  def getMaxTableNameLength(): Int

  @throws[SQLException]
  def getMaxTablesInSelect(): Int

  @throws[SQLException]
  def getMaxUserNameLength(): Int

  @throws[SQLException]
  def getDefaultTransactionIsolation(): Int

  @throws[SQLException]
  def supportsTransactions(): Boolean

  @throws[SQLException]
  def supportsTransactionIsolationLevel(level: Int): Boolean

  @throws[SQLException]
  def supportsDataDefinitionAndDataManipulationTransactions(): Boolean

  @throws[SQLException]
  def supportsDataManipulationTransactionsOnly(): Boolean

  @throws[SQLException]
  def dataDefinitionCausesTransactionCommit(): Boolean

  @throws[SQLException]
  def dataDefinitionIgnoredInTransactions(): Boolean

  @throws[SQLException]
  def getProcedures(catalog: String, schemaPattern: String, procedureNamePattern: String): ResultSet

  @throws[SQLException]
  def getProcedureColumns(catalog: String, schemaPattern: String, procedureNamePattern: String, columnNamePattern: String): ResultSet

  @throws[SQLException]
  def getTables(catalog: String, schemaPattern: String, tableNamePattern: String, types: scala.Array[String]): ResultSet

  @throws[SQLException]
  def getSchemas(): ResultSet

  @throws[SQLException]
  def getCatalogs(): ResultSet

  @throws[SQLException]
  def getTableTypes(): ResultSet

  @throws[SQLException]
  def getColumns(catalog: String, schemaPattern: String, tableNamePattern: String, columnNamePattern: String): ResultSet

  @throws[SQLException]
  def getColumnPrivileges(catalog: String, schema: String, table: String, columnNamePattern: String): ResultSet

  @throws[SQLException]
  def getTablePrivileges(catalog: String, schemaPattern: String, tableNamePattern: String): ResultSet

  @throws[SQLException]
  def getBestRowIdentifier(catalog: String, schema: String, table: String, scope: Int, nullable: Boolean): ResultSet

  @throws[SQLException]
  def getVersionColumns(catalog: String, schema: String, table: String): ResultSet

  @throws[SQLException]
  def getPrimaryKeys(catalog: String, schema: String, table: String): ResultSet

  @throws[SQLException]
  def getImportedKeys(catalog: String, schema: String, table: String): ResultSet

  @throws[SQLException]
  def getExportedKeys(catalog: String, schema: String, table: String): ResultSet

  @throws[SQLException]
  def getCrossReference(parentCatalog: String, parentSchema: String, parentTable: String, foreignCatalog: String, foreignSchema: String, foreignTable: String): ResultSet

  @throws[SQLException]
  def getTypeInfo(): ResultSet

  @throws[SQLException]
  def getIndexInfo(catalog: String, schema: String, table: String, unique: Boolean, approximate: Boolean): ResultSet

  @throws[SQLException]
  def supportsResultSetType(`type`: Int): Boolean

  @throws[SQLException]
  def supportsResultSetConcurrency(`type`: Int, concurrency: Int): Boolean

  @throws[SQLException]
  def ownUpdatesAreVisible(`type`: Int): Boolean

  @throws[SQLException]
  def ownDeletesAreVisible(`type`: Int): Boolean

  @throws[SQLException]
  def ownInsertsAreVisible(`type`: Int): Boolean

  @throws[SQLException]
  def othersUpdatesAreVisible(`type`: Int): Boolean

  @throws[SQLException]
  def othersDeletesAreVisible(`type`: Int): Boolean

  @throws[SQLException]
  def othersInsertsAreVisible(`type`: Int): Boolean

  @throws[SQLException]
  def updatesAreDetected(`type`: Int): Boolean

  @throws[SQLException]
  def deletesAreDetected(`type`: Int): Boolean

  @throws[SQLException]
  def insertsAreDetected(`type`: Int): Boolean

  @throws[SQLException]
  def supportsBatchUpdates(): Boolean

  @throws[SQLException]
  def getUDTs(catalog: String, schemaPattern: String, typeNamePattern: String, types: scala.Array[Int]): ResultSet

  @throws[SQLException]
  def getConnection(): Connection

  @throws[SQLException]
  def supportsSavepoints(): Boolean

  @throws[SQLException]
  def supportsNamedParameters(): Boolean

  @throws[SQLException]
  def supportsMultipleOpenResults(): Boolean

  @throws[SQLException]
  def supportsGetGeneratedKeys(): Boolean

  @throws[SQLException]
  def getSuperTypes(catalog: String, schemaPattern: String, typeNamePattern: String): ResultSet

  @throws[SQLException]
  def getSuperTables(catalog: String, schemaPattern: String, tableNamePattern: String): ResultSet

  @throws[SQLException]
  def getAttributes(catalog: String, schemaPattern: String, typeNamePattern: String, attributeNamePattern: String): ResultSet

  @throws[SQLException]
  def supportsResultSetHoldability(holdability: Int): Boolean

  @throws[SQLException]
  def getResultSetHoldability(): Int

  @throws[SQLException]
  def getDatabaseMajorVersion(): Int

  @throws[SQLException]
  def getDatabaseMinorVersion(): Int

  @throws[SQLException]
  def getJDBCMajorVersion(): Int

  @throws[SQLException]
  def getJDBCMinorVersion(): Int

  @throws[SQLException]
  def getSQLStateType(): Int

  @throws[SQLException]
  def locatorsUpdateCopy(): Boolean

  @throws[SQLException]
  def supportsStatementPooling(): Boolean

  @throws[SQLException]
  def getRowIdLifetime(): RowIdLifetime

  @throws[SQLException]
  def getSchemas(catalog: String, schemaPattern: String): ResultSet

  @throws[SQLException]
  def supportsStoredFunctionsUsingCallSyntax(): Boolean

  @throws[SQLException]
  def autoCommitFailureClosesAllResultSets(): Boolean

  @throws[SQLException]
  def getClientInfoProperties(): ResultSet

  @throws[SQLException]
  def getFunctions(catalog: String, schemaPattern: String, functionNamePattern: String): ResultSet

  @throws[SQLException]
  def getFunctionColumns(catalog: String, schemaPattern: String, functionNamePattern: String, columnNamePattern: String): ResultSet

  @throws[SQLException]
  def getPseudoColumns(catalog: String, schemaPattern: String, tableNamePattern: String, columnNamePattern: String): ResultSet

  @throws[SQLException]
  def generatedKeyAlwaysReturned(): Boolean

  /** The default returns 0. */
  @throws[SQLException]
  def getMaxLogicalLobSize(): Long =
    0L

  /** The default returns false. */
  @throws[SQLException]
  def supportsRefCursors(): Boolean =
    false

  /** The default returns false. */
  @throws[SQLException]
  def supportsSharding(): Boolean =
    false
}

object DatabaseMetaData {
  final val procedureResultUnknown = 0
  final val procedureNoResult = 1
  final val procedureReturnsResult = 2
  final val procedureColumnUnknown = 0
  final val procedureColumnIn = 1
  final val procedureColumnInOut = 2
  final val procedureColumnOut = 4
  final val procedureColumnReturn = 5
  final val procedureColumnResult = 3
  final val procedureNoNulls = 0
  final val procedureNullable = 1
  final val procedureNullableUnknown = 2
  final val columnNoNulls = 0
  final val columnNullable = 1
  final val columnNullableUnknown = 2
  final val bestRowTemporary = 0
  final val bestRowTransaction = 1
  final val bestRowSession = 2
  final val bestRowUnknown = 0
  final val bestRowNotPseudo = 1
  final val bestRowPseudo = 2
  final val versionColumnUnknown = 0
  final val versionColumnNotPseudo = 1
  final val versionColumnPseudo = 2
  final val importedKeyCascade = 0
  final val importedKeyRestrict = 1
  final val importedKeySetNull = 2
  final val importedKeyNoAction = 3
  final val importedKeySetDefault = 4
  final val importedKeyInitiallyDeferred = 5
  final val importedKeyInitiallyImmediate = 6
  final val importedKeyNotDeferrable = 7
  final val typeNoNulls = 0
  final val typeNullable = 1
  final val typeNullableUnknown = 2
  final val typePredNone = 0
  final val typePredChar = 1
  final val typePredBasic = 2
  final val typeSearchable = 3
  final val tableIndexStatistic: Short = 0
  final val tableIndexClustered: Short = 1
  final val tableIndexHashed: Short = 2
  final val tableIndexOther: Short = 3
  final val attributeNoNulls: Short = 0
  final val attributeNullable: Short = 1
  final val attributeNullableUnknown: Short = 2
  final val sqlStateXOpen = 1
  final val sqlStateSQL = 2
  final val sqlStateSQL99 = sqlStateSQL
  final val functionColumnUnknown = 0
  final val functionColumnIn = 1
  final val functionColumnInOut = 2
  final val functionColumnOut = 3
  final val functionReturn = 4
  final val functionColumnResult = 5
  final val functionNoNulls = 0
  final val functionNullable = 1
  final val functionNullableUnknown = 2
  final val functionResultUnknown = 0
  final val functionNoTable = 1
  final val functionReturnsTable = 2
}
