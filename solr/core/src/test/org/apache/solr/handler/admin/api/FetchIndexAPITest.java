/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.solr.handler.admin.api;

import static org.apache.solr.core.CoreContainer.ALLOW_PATHS_SYSPROP;

import org.apache.solr.SolrTestCase;
import org.apache.solr.client.solrj.RemoteSolrException;
import org.apache.solr.client.solrj.request.ReplicationApi;
import org.apache.solr.client.solrj.request.SolrQuery;
import org.apache.solr.common.SolrException;
import org.apache.solr.common.SolrInputDocument;
import org.apache.solr.util.ExternalPaths;
import org.apache.solr.util.SolrJettyTestRule;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;

/**
 * HTTP tests for {@code POST /api/cores/coreName/replication/fetchindex} and {@code PUT
 * /api/cores/coreName/replication/abortfetch} via the generated SolrJ requests.
 */
public class FetchIndexAPITest extends SolrTestCase {

  private static final String LEADER_CORE = "fetchIndexApiLeaderCore";
  private static final String FOLLOWER_CORE = "fetchIndexApiFollowerCore";

  @ClassRule public static final SolrJettyTestRule solrTestRule = new SolrJettyTestRule();

  @BeforeClass
  public static void setupSolr() throws Exception {
    System.setProperty(ALLOW_PATHS_SYSPROP, ExternalPaths.SERVER_HOME.toAbsolutePath().toString());
    System.setProperty("solr.security.allow.urls.enabled", "false");
    solrTestRule.startSolr(createTempDir());
    solrTestRule.newCollection(LEADER_CORE).withConfigSet(ExternalPaths.DEFAULT_CONFIGSET).create();
    solrTestRule
        .newCollection(FOLLOWER_CORE)
        .withConfigSet(ExternalPaths.DEFAULT_CONFIGSET)
        .create();
  }

  @Test
  public void testFetchIndexWithoutLeaderUrlIsRejected() {
    var request = new ReplicationApi.FetchIndex(FOLLOWER_CORE);
    RemoteSolrException ex =
        expectThrows(
            RemoteSolrException.class,
            () -> request.process(solrTestRule.getSolrClient(FOLLOWER_CORE)));
    assertEquals(SolrException.ErrorCode.BAD_REQUEST.code, ex.code());
  }

  @Test
  public void testAbortFetchWithoutFollowerIsRejected() {
    // The leader core never fetches, so it has no IndexFetcher; the follower core may by now.
    var request = new ReplicationApi.AbortFetch(LEADER_CORE);
    RemoteSolrException ex =
        expectThrows(
            RemoteSolrException.class,
            () -> request.process(solrTestRule.getSolrClient(LEADER_CORE)));
    assertEquals(SolrException.ErrorCode.BAD_REQUEST.code, ex.code());
  }

  @Test
  public void testFetchIndexFromLeaderAndWait() throws Exception {
    try (var leader = solrTestRule.getSolrClient(LEADER_CORE)) {
      var doc = new SolrInputDocument();
      doc.addField("id", "1");
      leader.add(doc);
      leader.commit();
    }

    var request = new ReplicationApi.FetchIndex(FOLLOWER_CORE);
    request.setLeaderUrl(solrTestRule.getBaseUrl() + "/" + LEADER_CORE);
    request.setWait(true);
    var response = request.process(solrTestRule.getSolrClient(FOLLOWER_CORE));
    assertNull(response.error);

    try (var follower = solrTestRule.getSolrClient(FOLLOWER_CORE)) {
      assertEquals(1, follower.query(new SolrQuery("*:*")).getResults().getNumFound());
    }
  }
}
