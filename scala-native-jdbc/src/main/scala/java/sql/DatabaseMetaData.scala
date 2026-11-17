package java.sql

trait DatabaseMetaData extends Wrapper {
  def getDatabaseProductName(): String
  def getDatabaseProductVersion(): String
  def getDriverName(): String
  def getDriverVersion(): String
  def getDriverMajorVersion(): Int
  def getDriverMinorVersion(): Int
  def getDatabaseMajorVersion(): Int
  def getDatabaseMinorVersion(): Int
  def getJDBCMajorVersion(): Int
  def getJDBCMinorVersion(): Int
  def getURL(): String
  def getUserName(): String
  def isReadOnly(): Boolean
  def supportsTransactions(): Boolean
  // JDK 1.8 default method
  def supportsRefCursors(): Boolean = false
  def getConnection(): Connection
  def getTables(
      catalog: String,
      schemaPattern: String,
      tableNamePattern: String,
      types: scala.Array[String]
  ): ResultSet
  def getColumns(
      catalog: String,
      schemaPattern: String,
      tableNamePattern: String,
      columnNamePattern: String
  ): ResultSet
  def getPrimaryKeys(catalog: String, schema: String, table: String): ResultSet
  def getImportedKeys(catalog: String, schema: String, table: String): ResultSet
  def getExportedKeys(catalog: String, schema: String, table: String): ResultSet
  def getIndexInfo(
      catalog: String,
      schema: String,
      table: String,
      unique: Boolean,
      approximate: Boolean
  ): ResultSet
  def getSchemas(): ResultSet
  def getCatalogs(): ResultSet
  def getTableTypes(): ResultSet
  def getTypeInfo(): ResultSet
  def getProcedures(
      catalog: String,
      schemaPattern: String,
      procedureNamePattern: String
  ): ResultSet
  def getProcedureColumns(
      catalog: String,
      schemaPattern: String,
      procedureNamePattern: String,
      columnNamePattern: String
  ): ResultSet
  def getFunctions(
      catalog: String,
      schemaPattern: String,
      functionNamePattern: String
  ): ResultSet
  def getFunctionColumns(
      catalog: String,
      schemaPattern: String,
      functionNamePattern: String,
      columnNamePattern: String
  ): ResultSet
  def getMaxConnections(): Int
  def getSearchStringEscape(): String
  def supportsSchemasInTableDefinitions(): Boolean
  def supportsSchemasInDataManipulation(): Boolean
  def storesUpperCaseIdentifiers(): Boolean
  def storesLowerCaseIdentifiers(): Boolean
  def storesMixedCaseIdentifiers(): Boolean
  def supportsMixedCaseIdentifiers(): Boolean
  def storesUpperCaseQuotedIdentifiers(): Boolean
  def storesLowerCaseQuotedIdentifiers(): Boolean
  def storesMixedCaseQuotedIdentifiers(): Boolean
  def supportsMixedCaseQuotedIdentifiers(): Boolean
  def getIdentifierQuoteString(): String
  def getSQLKeywords(): String
  def getNumericFunctions(): String
  def getStringFunctions(): String
  def getSystemFunctions(): String
  def getTimeDateFunctions(): String
  def supportsGroupBy(): Boolean
  def supportsOuterJoins(): Boolean
  def supportsFullOuterJoins(): Boolean
  def supportsLimitedOuterJoins(): Boolean
  def getDefaultTransactionIsolation(): Int
  def supportsTransactionIsolationLevel(level: Int): Boolean
  def dataDefinitionCausesTransactionCommit(): Boolean
  def dataDefinitionIgnoredInTransactions(): Boolean
  def supportsResultSetType(`type`: Int): Boolean
  def supportsResultSetConcurrency(`type`: Int, concurrency: Int): Boolean
  def supportsResultSetHoldability(holdability: Int): Boolean
  def getResultSetHoldability(): Int
  def supportsStoredProcedures(): Boolean
  def supportsSubqueriesInComparisons(): Boolean
  def supportsSubqueriesInExists(): Boolean
  def supportsSubqueriesInIns(): Boolean
  def supportsCorrelatedSubqueries(): Boolean
  def supportsUnion(): Boolean
  def supportsUnionAll(): Boolean
  def supportsBatchUpdates(): Boolean
  def supportsSavepoints(): Boolean
  def supportsGetGeneratedKeys(): Boolean
  def supportsMultipleOpenResults(): Boolean
  def supportsColumnAliasing(): Boolean
  def nullsAreSortedHigh(): Boolean
  def nullsAreSortedLow(): Boolean
  def nullsAreSortedAtStart(): Boolean
  def nullsAreSortedAtEnd(): Boolean
  def supportsExpressionsInOrderBy(): Boolean
  def supportsOrderByUnrelated(): Boolean
  def supportsGroupByUnrelated(): Boolean
  def supportsGroupByBeyondSelect(): Boolean
  def supportsAlterTableWithAddColumn(): Boolean
  def supportsAlterTableWithDropColumn(): Boolean
  def supportsTableCorrelationNames(): Boolean
  def supportsDifferentTableCorrelationNames(): Boolean
  def supportsConvert(): Boolean
  def supportsConvert(fromType: Int, toType: Int): Boolean
  def supportsLikeEscapeClause(): Boolean
  def supportsMultipleResultSets(): Boolean
  def supportsMultipleTransactions(): Boolean
  def supportsNonNullableColumns(): Boolean
  def supportsMinimumSQLGrammar(): Boolean
  def supportsCoreSQLGrammar(): Boolean
  def supportsExtendedSQLGrammar(): Boolean
  def supportsANSI92EntryLevelSQL(): Boolean
  def supportsANSI92IntermediateSQL(): Boolean
  def supportsANSI92FullSQL(): Boolean
  def supportsIntegrityEnhancementFacility(): Boolean
  def isCatalogAtStart(): Boolean
  def getCatalogSeparator(): String
  def getCatalogTerm(): String
  def getSchemaTerm(): String
  def getProcedureTerm(): String
  def getMaxTableNameLength(): Int
  def getMaxColumnNameLength(): Int
  def getMaxColumnsInTable(): Int
  def getMaxColumnsInIndex(): Int
  def getMaxColumnsInSelect(): Int
  def getMaxColumnsInGroupBy(): Int
  def getMaxColumnsInOrderBy(): Int
  def getMaxIndexLength(): Int
  def getMaxSchemaNameLength(): Int
  def getMaxProcedureNameLength(): Int
  def getMaxCatalogNameLength(): Int
  def getMaxRowSize(): Int
  def doesMaxRowSizeIncludeBlobs(): Boolean
  def getMaxStatementLength(): Int
  def getMaxStatements(): Int
  def getMaxUserNameLength(): Int
  def getMaxCharLiteralLength(): Int
  def getMaxBinaryLiteralLength(): Int
  def supportsPositionedDelete(): Boolean
  def supportsPositionedUpdate(): Boolean
  def supportsSelectForUpdate(): Boolean
  def supportsDataManipulationTransactionsOnly(): Boolean
  def supportsOpenCursorsAcrossCommit(): Boolean
  def supportsOpenCursorsAcrossRollback(): Boolean
  def supportsOpenStatementsAcrossCommit(): Boolean
  def supportsOpenStatementsAcrossRollback(): Boolean
  def allProceduresAreCallable(): Boolean
  def allTablesAreSelectable(): Boolean
  def usesLocalFiles(): Boolean
  def usesLocalFilePerTable(): Boolean
  def getExtraNameCharacters(): String
  def supportsNamedParameters(): Boolean
  def supportsStatementPooling(): Boolean
  def supportsStoredFunctionsUsingCallSyntax(): Boolean
  def autoCommitFailureClosesAllResultSets(): Boolean
  def generatedKeyAlwaysReturned(): Boolean
  def getRowIdLifetime(): RowIdLifetime
  def getClientInfoProperties(): ResultSet
  def getCrossReference(
      parentCatalog: String,
      parentSchema: String,
      parentTable: String,
      foreignCatalog: String,
      foreignSchema: String,
      foreignTable: String
  ): ResultSet
  def getUDTs(
      catalog: String,
      schemaPattern: String,
      typeNamePattern: String,
      types: scala.Array[Int]
  ): ResultSet
  def getSuperTypes(
      catalog: String,
      schemaPattern: String,
      typeNamePattern: String
  ): ResultSet
  def getSuperTables(
      catalog: String,
      schemaPattern: String,
      tableNamePattern: String
  ): ResultSet
  def getAttributes(
      catalog: String,
      schemaPattern: String,
      typeNamePattern: String,
      attributeNamePattern: String
  ): ResultSet
  def getBestRowIdentifier(
      catalog: String,
      schema: String,
      table: String,
      scope: Int,
      nullable: Boolean
  ): ResultSet
  def getVersionColumns(
      catalog: String,
      schema: String,
      table: String
  ): ResultSet
  def getColumnPrivileges(
      catalog: String,
      schema: String,
      table: String,
      columnNamePattern: String
  ): ResultSet
  def getTablePrivileges(
      catalog: String,
      schemaPattern: String,
      tableNamePattern: String
  ): ResultSet
  def getPseudoColumns(
      catalog: String,
      schemaPattern: String,
      tableNamePattern: String,
      columnNamePattern: String
  ): ResultSet

  // Remaining java.sql.DatabaseMetaData members (JDK 1.4-9) that callers compiled against the JDK
  // can reach; without them such calls fail at nativeLink.
  def getSchemas(catalog: String, schemaPattern: String): ResultSet
  def nullPlusNonNullIsNull(): Boolean
  def supportsSchemasInProcedureCalls(): Boolean
  def supportsSchemasInIndexDefinitions(): Boolean
  def supportsSchemasInPrivilegeDefinitions(): Boolean
  def supportsCatalogsInDataManipulation(): Boolean
  def supportsCatalogsInProcedureCalls(): Boolean
  def supportsCatalogsInTableDefinitions(): Boolean
  def supportsCatalogsInIndexDefinitions(): Boolean
  def supportsCatalogsInPrivilegeDefinitions(): Boolean
  def supportsSubqueriesInQuantifieds(): Boolean
  def getMaxCursorNameLength(): Int
  def getMaxTablesInSelect(): Int
  def supportsDataDefinitionAndDataManipulationTransactions(): Boolean
  def ownUpdatesAreVisible(`type`: Int): Boolean
  def ownDeletesAreVisible(`type`: Int): Boolean
  def ownInsertsAreVisible(`type`: Int): Boolean
  def othersUpdatesAreVisible(`type`: Int): Boolean
  def othersDeletesAreVisible(`type`: Int): Boolean
  def othersInsertsAreVisible(`type`: Int): Boolean
  def updatesAreDetected(`type`: Int): Boolean
  def deletesAreDetected(`type`: Int): Boolean
  def insertsAreDetected(`type`: Int): Boolean
  def getSQLStateType(): Int
  def locatorsUpdateCopy(): Boolean
  // JDK 1.8 default method
  def getMaxLogicalLobSize(): Long = 0
  // JDK 9 default method
  def supportsSharding(): Boolean = false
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
