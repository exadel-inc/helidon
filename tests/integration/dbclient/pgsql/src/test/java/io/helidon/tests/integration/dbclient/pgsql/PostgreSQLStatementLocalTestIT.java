/*
 * Copyright (c) 2024, 2026 Oracle and/or its affiliates.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.helidon.tests.integration.dbclient.pgsql;

import java.util.List;

import io.helidon.dbclient.DbClientException;
import io.helidon.dbclient.DbExecute;
import io.helidon.dbclient.DbRow;
import io.helidon.tests.integration.dbclient.common.LocalTextContext;
import io.helidon.tests.integration.dbclient.common.StatementTest;
import io.helidon.tests.integration.dbclient.common.StatementTestImpl;
import io.helidon.tests.integration.dbclient.common.model.Pokemon;
import io.helidon.tests.integration.dbclient.common.model.Pokemons;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Local statement test.
 */
final class PostgreSQLStatementLocalTestIT extends PostgreSQLLocalTest implements StatementTest {

    static LocalTextContext<StatementTestImpl> ctx;

    @BeforeAll
    static void setUp() {
        ctx = context(StatementTestImpl::new);
    }

    @Test
    @Override
    public void testCreateNamedQueryNonExistentStmt() {
        ctx.delegate().testCreateNamedQueryNonExistentStmt();
    }

    @Test
    @Override
    public void testCreateNamedQueryNamedAndOrderArgsWithoutArgs() {
        ctx.delegate().testCreateNamedQueryNamedAndOrderArgsWithoutArgs();
    }

    @Test
    @Override
    public void testCreateNamedQueryNamedAndOrderArgsWithArgs() {
        ctx.delegate().testCreateNamedQueryNamedAndOrderArgsWithArgs();
    }

    @Test
    @Override
    public void testCreateNamedQueryNamedArgsSetOrderArg() {
        ctx.delegate().testCreateNamedQueryNamedArgsSetOrderArg();
    }

    @Test
    @Override
    public void testCreateNamedQueryOrderArgsSetNamedArg() {
        ctx.delegate().testCreateNamedQueryOrderArgsSetNamedArg();
    }

    @Test
    @Override
    public void testGetArrayParams() {
        ctx.delegate().testGetArrayParams();
    }

    @Test
    @Override
    public void testGetListParams() {
        ctx.delegate().testGetListParams();
    }

    @Test
    @Override
    public void testGetMapParams() {
        ctx.delegate().testGetMapParams();
    }

    @Test
    @Override
    public void testGetOrderParam() {
        ctx.delegate().testGetOrderParam();
    }

    @Test
    @Override
    public void testGetNamedParam() {
        ctx.delegate().testGetNamedParam();
    }

    @Test
    @Override
    public void testGetMappedNamedParam() {
        ctx.delegate().testGetMappedNamedParam();
    }

    @Test
    @Override
    public void testGetMappedOrderParam() {
        ctx.delegate().testGetMappedOrderParam();
    }

    @Test
    @Override
    public void testQueryArrayParams() {
        ctx.delegate().testQueryArrayParams();
    }

    @Test
    @Override
    public void testQueryListParams() {
        ctx.delegate().testQueryListParams();
    }

    @Test
    @Override
    public void testQueryMapParams() {
        ctx.delegate().testQueryMapParams();
    }

    @Test
    @Override
    public void testQueryMapMissingParams() {
        ctx.delegate().testQueryMapMissingParams();
    }

    @Test
    @Override
    public void testQueryOrderParam() {
        ctx.delegate().testQueryOrderParam();
    }

    @Test
    @Override
    public void testQueryNamedParam() {
        ctx.delegate().testQueryNamedParam();
    }

    @Test
    @Override
    public void testQueryMappedNamedParam() {
        ctx.delegate().testQueryMappedNamedParam();
    }

    @Test
    @Override
    public void testQueryMappedOrderParam() {
        ctx.delegate().testQueryMappedOrderParam();
    }

    @Test
    @Override
    public void testDmlArrayParams() {
        ctx.delegate().testDmlArrayParams();
    }

    @Test
    @Override
    public void testDmlListParams() {
        ctx.delegate().testDmlListParams();
    }

    @Test
    @Override
    public void testDmlMapParams() {
        ctx.delegate().testDmlMapParams();
    }

    @Test
    @Override
    public void testDmlOrderParam() {
        ctx.delegate().testDmlOrderParam();
    }

    @Test
    @Override
    public void testDmlNamedParam() {
        ctx.delegate().testDmlNamedParam();
    }

    @Test
    @Override
    public void testDmlMappedNamedParam() {
        ctx.delegate().testDmlMappedNamedParam();
    }

    @Test
    @Override
    public void testDmlMappedOrderParam() {
        ctx.delegate().testDmlMappedOrderParam();
    }

    @Test
    void testUnquotedIdentifiersFoldToLowerCase() {
        DbExecute exec = ctx.db().execute();
        Pokemon pokemon = Pokemons.PIKACHU;

        // unquoted identifiers are folded to lower case, whatever case they are written in
        DbRow row = exec.get("SELECT ID, NAME FROM POKEMONS WHERE ID = ?", pokemon.id()).orElseThrow();
        assertThat(row.column(1).name(), is("id"));
        assertThat(row.column(2).name(), is("name"));
        assertThat(row.column(2).get(String.class), is(pokemon.name()));

        // a quoted lower case identifier matches the folded name
        row = exec.get("SELECT \"name\" FROM \"pokemons\" WHERE \"id\" = ?", pokemon.id()).orElseThrow();
        assertThat(row.column(1).get(String.class), is(pokemon.name()));

        // a quoted identifier is case-sensitive, the table was created unquoted as Pokemons
        assertThrows(DbClientException.class,
                     () -> exec.get("SELECT name FROM \"Pokemons\" WHERE id = ?", pokemon.id()));
    }

    @Test
    void testQuotedMixedCaseIdentifiers() {
        DbExecute exec = ctx.db().execute();
        exec.dml("DROP TABLE IF EXISTS \"CaseTest\"");
        exec.dml("CREATE TABLE \"CaseTest\" (\"Id\" INTEGER NOT NULL PRIMARY KEY, \"MixedName\" VARCHAR(64))");
        try {
            assertThat(exec.insert("INSERT INTO \"CaseTest\" (\"Id\", \"MixedName\") VALUES (?, ?)", 1, "Mixed"), is(1L));

            // quoted identifiers preserve their case, also in the result column names
            DbRow row = exec.get("SELECT \"Id\", \"MixedName\" FROM \"CaseTest\" WHERE \"Id\" = ?", 1).orElseThrow();
            assertThat(row.column(1).name(), is("Id"));
            assertThat(row.column(2).name(), is("MixedName"));
            assertThat(row.column(2).get(String.class), is("Mixed"));

            // an unquoted alias is folded to lower case, a quoted alias keeps its case
            row = exec.get("SELECT \"MixedName\" AS Alias, \"MixedName\" AS \"Alias\" FROM \"CaseTest\"").orElseThrow();
            assertThat(row.column(1).name(), is("alias"));
            assertThat(row.column(2).name(), is("Alias"));

            // unquoted references to mixed case identifiers are folded to lower case and do not match
            assertThrows(DbClientException.class, () -> exec.query("SELECT * FROM CaseTest").toList());
            assertThrows(DbClientException.class, () -> exec.query("SELECT MixedName FROM \"CaseTest\"").toList());
            assertThrows(DbClientException.class, () -> exec.query("SELECT \"mixedname\" FROM \"CaseTest\"").toList());

            List<String> names = exec.query("SELECT \"MixedName\" FROM \"CaseTest\"")
                    .map(it -> it.column(1).get(String.class))
                    .toList();
            assertThat(names, contains("Mixed"));
        } finally {
            exec.dml("DROP TABLE \"CaseTest\"");
        }
    }
}
