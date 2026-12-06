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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Test double for {@link DelegateConditionUpdater}. It keeps the names published per property and
 * checks the ordering contract against the registry at the time of each update: every published name
 * is already in the registry, and every name that leaves the list is still in it.
 */
class RecordingDelegateConditionUpdater implements DelegateConditionUpdater {

	private final Map<String, Object> registry;
	private final Map<String, Set<String>> names = new HashMap<>();
	private final List<String> violations = new ArrayList<>();
	private int updates;

	RecordingDelegateConditionUpdater(Map<String, Object> registry) {
		this.registry = registry;
	}

	@Override
	public synchronized void update(String property, Collection<String> delegateNames) {
		updates++;
		Set<String> current = new TreeSet<>(delegateNames);
		for (String name : current) {
			if (!registry.containsKey(name)) {
				violations.add("published before registry put: " + name);
			}
		}
		for (String name : names.getOrDefault(property, Set.of())) {
			if (!current.contains(name) && !registry.containsKey(name)) {
				violations.add("withdrawn after registry remove: " + name);
			}
		}
		names.put(property, current);
	}

	synchronized Set<String> names(String property) {
		return names.getOrDefault(property, Set.of());
	}

	synchronized int updates() {
		return updates;
	}

	synchronized List<String> violations() {
		return List.copyOf(violations);
	}
}
