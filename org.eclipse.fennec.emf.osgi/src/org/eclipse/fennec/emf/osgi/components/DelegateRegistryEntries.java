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

import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.osgi.framework.Constants;

/**
 * The bookkeeping shared by the four delegate whiteboards. It keeps all bound delegate services per
 * delegate URI ({@code emf.configuratorName}) and puts the best one into the EMF registry, using the
 * standard {@link org.osgi.framework.ServiceReference} ordering: the highest {@code service.ranking}
 * wins, on a tie the lowest {@code service.id}. When the winner goes away, the runner-up takes its
 * place, and a losing service can no longer remove the winner.
 * <p>
 * The URIs are published through the {@link DelegateConditionUpdater}: a new URI after the registry
 * holds its delegate, a vanished URI before the registry drops it.
 *
 * @author Mark Hoffmann
 * @since 06.12.2026
 */
final class DelegateRegistryEntries {

	private static final Logger LOG = Logger.getLogger(DelegateRegistryEntries.class.getName());

	/** One bound delegate service */
	private record Candidate(Object delegate, String name, long serviceId, int ranking) {

		/** Best candidate first: highest ranking, then lowest id */
		static final Comparator<Candidate> ORDER = Comparator.comparingInt(Candidate::ranking).reversed()
				.thenComparingLong(Candidate::serviceId);

		String describe() {
			return String.format("%s (service.id=%d, service.ranking=%d)", delegate.getClass().getName(), serviceId,
					ranking);
		}
	}

	private final Map<String, Object> registry;
	private final String conditionProperty;
	private final DelegateConditionUpdater condition;
	private final String label;
	private final Object lock = new Object();
	private final Map<Long, Candidate> candidatesById = new HashMap<>();
	private final Map<String, List<Candidate>> candidatesByName = new HashMap<>();

	/**
	 * Creates a new instance.
	 * @param registry the EMF delegate registry to populate
	 * @param conditionProperty the delegates condition property for this kind of delegate
	 * @param condition the updater of the delegates condition
	 * @param label a human readable name of the delegate kind, for logging
	 */
	DelegateRegistryEntries(Map<String, Object> registry, String conditionProperty,
			DelegateConditionUpdater condition, String label) {
		this.registry = requireNonNull(registry);
		this.conditionProperty = requireNonNull(conditionProperty);
		this.condition = requireNonNull(condition);
		this.label = requireNonNull(label);
	}

	/**
	 * Binds a delegate service, or rebinds it after its properties changed.
	 * @param delegate the delegate, factory or descriptor
	 * @param properties its service properties
	 */
	void bind(Object delegate, Map<String, Object> properties) {
		requireNonNull(delegate);
		requireNonNull(properties);
		long serviceId = serviceId(properties);
		String name = name(properties);
		synchronized (lock) {
			if (name == null) {
				LOG.warning(() -> String.format("Ignoring the %s %s with service.id %d, it has no %s", label,
						delegate.getClass().getName(), serviceId, EMFNamespaces.EMF_CONFIGURATOR_NAME));
				// an update may have dropped the name of a bound service
				unbindLocked(candidatesById.remove(serviceId));
				return;
			}
			Candidate candidate = new Candidate(delegate, name, serviceId, ranking(properties));
			Candidate previous = candidatesById.put(serviceId, candidate);
			List<Candidate> candidates;
			boolean newName;
			if (previous != null && previous.name().equals(name)) {
				// a changed ranking: the name stays, so the condition does not change
				candidates = candidatesByName.get(name);
				candidates.remove(previous);
				newName = false;
			} else {
				unbindLocked(previous);
				candidates = candidatesByName.computeIfAbsent(name, n -> new ArrayList<>());
				newName = candidates.isEmpty();
			}
			candidates.add(candidate);
			candidates.sort(Candidate.ORDER);
			reportClash(name, candidates);
			registry.put(name, candidates.get(0).delegate());
			if (newName) {
				publishNames();
			}
		}
	}

	/**
	 * Unbinds a delegate service.
	 * @param properties its service properties
	 */
	void unbind(Map<String, Object> properties) {
		requireNonNull(properties);
		long serviceId = serviceId(properties);
		synchronized (lock) {
			Candidate candidate = candidatesById.remove(serviceId);
			if (candidate == null) {
				LOG.fine(() -> String.format("Ignoring the removal of an unknown %s with service.id %d", label,
						serviceId));
				return;
			}
			unbindLocked(candidate);
		}
	}

	private void unbindLocked(Candidate candidate) {
		if (candidate == null) {
			return;
		}
		String name = candidate.name();
		List<Candidate> candidates = candidatesByName.get(name);
		if (candidates == null || !candidates.remove(candidate)) {
			return;
		}
		if (candidates.isEmpty()) {
			candidatesByName.remove(name);
			// dependants go before the delegate does
			publishNames();
			// only remove what we put there
			registry.remove(name, candidate.delegate());
		} else {
			registry.put(name, candidates.get(0).delegate());
		}
	}

	private void publishNames() {
		condition.update(conditionProperty, List.copyOf(candidatesByName.keySet()));
	}

	private void reportClash(String name, List<Candidate> candidates) {
		if (candidates.size() < 2) {
			return;
		}
		Candidate winner = candidates.get(0);
		String losers = candidates.stream()
				.skip(1)
				.map(Candidate::describe)
				.collect(Collectors.joining(", "));
		LOG.warning(() -> String.format(
				"Several %s services claim '%s'. Using %s, ignoring %s. Use service.ranking to make the choice explicit.",
				label, name, winner.describe(), losers));
	}

	private static String name(Map<String, Object> properties) {
		Object name = properties.get(EMFNamespaces.EMF_CONFIGURATOR_NAME);
		return name instanceof String s && !s.isBlank() ? s : null;
	}

	private static long serviceId(Map<String, Object> properties) {
		Object id = properties.get(Constants.SERVICE_ID);
		requireNonNull(id, "The delegate service properties must contain a service.id");
		return id instanceof Number number ? number.longValue() : Long.parseLong(id.toString());
	}

	/** As for service references, a missing or non Integer ranking counts as 0 */
	private static int ranking(Map<String, Object> properties) {
		return properties.get(Constants.SERVICE_RANKING) instanceof Integer ranking ? ranking : 0;
	}
}
