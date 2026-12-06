/********************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Data In Motion Consulting - initial implementation
 ********************************************************************/
package org.eclipse.fennec.emf.osgi.components;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Constants;

/**
 * Tests for {@link DelegateRegistryEntries}.
 */
class DelegateRegistryEntriesTest {

	private static final String PROPERTY = EMFNamespaces.EMF_VALIDATION_DELEGATE;
	private static final String URI_A = "http://example.org/a";
	private static final String URI_B = "http://example.org/b";

	private Map<String, Object> registry;
	private RecordingDelegateConditionUpdater condition;
	private DelegateRegistryEntries entries;

	@BeforeEach
	void setUp() {
		registry = new HashMap<>();
		condition = new RecordingDelegateConditionUpdater(registry);
		entries = new DelegateRegistryEntries(registry, PROPERTY, condition, "test delegate");
	}

	@AfterEach
	void checkOrdering() {
		assertEquals(List.of(), condition.violations());
	}

	private static Map<String, Object> properties(String name, long serviceId, int ranking) {
		Map<String, Object> properties = new HashMap<>();
		if (name != null) {
			properties.put(EMFNamespaces.EMF_CONFIGURATOR_NAME, name);
		}
		properties.put(Constants.SERVICE_ID, serviceId);
		properties.put(Constants.SERVICE_RANKING, ranking);
		return properties;
	}

	@Test
	void conditionListsAllNames() {
		entries.bind("a", properties(URI_A, 1, 0));
		entries.bind("b", properties(URI_B, 2, 0));

		assertEquals(Set.of(URI_A, URI_B), condition.names(PROPERTY));
		assertSame("a", registry.get(URI_A));
		assertSame("b", registry.get(URI_B));
	}

	@Test
	void sameRankingKeepsTheOlderService() {
		entries.bind("first", properties(URI_A, 1, 0));
		entries.bind("second", properties(URI_A, 2, 0));

		assertSame("first", registry.get(URI_A));
	}

	@Test
	void secondCandidateDoesNotUpdateTheCondition() {
		entries.bind("first", properties(URI_A, 1, 0));
		int updates = condition.updates();

		entries.bind("second", properties(URI_A, 2, 5));
		entries.unbind(properties(URI_A, 2, 5));

		assertEquals(updates, condition.updates());
		assertSame("first", registry.get(URI_A));
	}

	@Test
	void rankingUpdateDoesNotUpdateTheCondition() {
		entries.bind("first", properties(URI_A, 1, 0));
		int updates = condition.updates();

		entries.bind("first", properties(URI_A, 1, 7));

		assertEquals(updates, condition.updates());
		assertSame("first", registry.get(URI_A));
	}

	@Test
	void updatedNameMovesTheEntry() {
		entries.bind("x", properties(URI_A, 1, 0));
		entries.bind("x", properties(URI_B, 1, 0));

		assertFalse(registry.containsKey(URI_A));
		assertSame("x", registry.get(URI_B));
		assertEquals(Set.of(URI_B), condition.names(PROPERTY));
	}

	@Test
	void updateWithoutNameRemovesTheEntry() {
		entries.bind("x", properties(URI_A, 1, 0));
		entries.bind("x", properties(null, 1, 0));

		assertFalse(registry.containsKey(URI_A));
		assertEquals(Set.of(), condition.names(PROPERTY));
	}

	@Test
	void serviceWithoutNameIsIgnored() {
		entries.bind("x", properties(null, 1, 0));
		entries.bind("y", properties(" ", 2, 0));

		assertTrue(registry.isEmpty());
		assertEquals(0, condition.updates());
	}

	@Test
	void unknownUnbindIsIgnored() {
		entries.bind("a", properties(URI_A, 1, 0));
		entries.unbind(properties(URI_A, 99, 0));

		assertSame("a", registry.get(URI_A));
	}

	@Test
	void foreignRegistryEntryIsNotRemoved() {
		entries.bind("a", properties(URI_A, 1, 0));
		registry.put(URI_A, "foreign");

		entries.unbind(properties(URI_A, 1, 0));

		assertSame("foreign", registry.get(URI_A));
		assertEquals(Set.of(), condition.names(PROPERTY));
	}

	@Test
	void missingServiceIdIsRejected() {
		Map<String, Object> properties = Map.of(EMFNamespaces.EMF_CONFIGURATOR_NAME, URI_A);
		assertThrows(NullPointerException.class, () -> entries.bind("a", properties));
	}

	@Test
	void concurrentBindAndUnbindEndsConsistent() throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(8);
		try {
			List<Future<?>> futures = new ArrayList<>();
			for (int t = 0; t < 8; t++) {
				int thread = t;
				futures.add(executor.submit(() -> {
					for (int i = 0; i < 500; i++) {
						long id = thread * 1000L + i;
						String name = "http://example.org/" + (i % 10);
						entries.bind("d" + id, properties(name, id, i % 3));
						if (i % 2 == 0) {
							entries.unbind(properties(name, id, i % 3));
						}
					}
				}));
			}
			for (Future<?> future : futures) {
				future.get(30, TimeUnit.SECONDS);
			}
		} finally {
			executor.shutdownNow();
		}
		assertEquals(registry.keySet(), condition.names(PROPERTY));
		// i % 10 even is always unbound again, so only the five odd names stay
		assertEquals(5, registry.size());
	}
}
