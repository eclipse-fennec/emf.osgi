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
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource.Factory;
import org.eclipse.emf.ecore.resource.Resource.Factory.Registry;
import org.eclipse.emf.ecore.resource.impl.ResourceFactoryRegistryImpl;
import org.eclipse.fennec.emf.osgi.annotation.provide.EMFConfigurator;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.eclipse.fennec.emf.osgi.ecore.FennecXMLResourceFactory;
import org.osgi.annotation.versioning.ProviderType;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.util.converter.Converters;

import aQute.bnd.annotation.service.ServiceCapability;

/**
 * Component for the {@link ResourceFactoryRegistryImpl}. We add new Resource.Factories dynamically.
 * <p>
 * Several factories may claim the same content type, file extension or protocol. The component keeps
 * all candidates per key and maps the key to the best one, using the standard
 * {@link org.osgi.framework.ServiceReference} ordering: the highest {@code service.ranking} wins, on a
 * tie the lowest {@code service.id}. The built-in {@link FennecXMLResourceFactory} is a fallback that
 * any factory service claiming the same key overrides. When the winner goes away, the runner-up takes
 * its place. A clash between two factory services is logged as a warning, because two bundles claiming
 * one key is a deployment problem even when the ranking resolves it.
 *
 * @author Mark Hoffmann
 * @since 25.07.2017
 */
@Component(name=DefaultResourceFactoryRegistryComponent.COMPONENT_NAME)
@ServiceCapability(value = Registry.class)
@ProviderType
public class DefaultResourceFactoryRegistryComponent extends SelfRegisteringServiceComponent {

	/** DEFAULT_RESOURCE_FACTORY_REGISTRY */
	public static final String COMPONENT_NAME = "DefaultResourceFactoryRegistry";
	private static final Logger LOGGER = Logger.getLogger(DefaultResourceFactoryRegistryComponent.class.getName());

	/** The kinds of keys a factory can claim, each backed by one map of the registry */
	private enum KeyKind {
		CONTENT_TYPE("content type"), FILE_EXTENSION("file extension"), PROTOCOL("protocol");

		private final String label;

		KeyKind(String label) {
			this.label = label;
		}
	}

	/**
	 * One bound factory together with the keys it claims and the values that define its rank.
	 */
	private record Candidate(Factory factory, long serviceId, int ranking, boolean fallback,
			Map<KeyKind, Set<String>> keys, Map<String, Object> properties) {

		/** Best candidate first: services before the fallback, then highest ranking, then lowest id */
		static final Comparator<Candidate> ORDER = Comparator.comparing(Candidate::fallback)
				.thenComparing(Comparator.comparingInt(Candidate::ranking).reversed())
				.thenComparingLong(Candidate::serviceId);

		String describe() {
			return String.format("%s (service.id=%d, service.ranking=%d)", factory.getClass().getName(), serviceId,
					ranking);
		}
	}

	private final Registry registry;
	private final Object lock = new Object();
	private final Map<Long, Candidate> candidatesById = new HashMap<>();
	private final Map<KeyKind, Map<String, List<Candidate>>> candidatesByKey = new HashMap<>();

	/**
	 * Creates a new instance.
	 */
	@Activate
	public DefaultResourceFactoryRegistryComponent(BundleContext ctx,
			@Reference(name="ePackageRegistry")
			EPackage.Registry packageRegistry) {
		super(ctx, COMPONENT_NAME, Map.of());
		registry = new ResourceFactoryRegistryImpl();
		for (KeyKind kind : KeyKind.values()) {
			candidatesByKey.put(kind, new HashMap<>());
		}
		registerService(ctx, Registry.class, registry);
		bind(new FennecXMLResourceFactory(packageRegistry), FennecXMLResourceFactory.PROPERTIES, true);
	}

	@Deactivate
	public void deactivate() {
		doDeactivate();
	}

	/**
	 * We let inject the resource factories. The better service wins, see the class documentation.
	 * @param factory the factory to add
	 * @param properties the factories service properties
	 */
	@Reference(cardinality = ReferenceCardinality.MULTIPLE,
			policy = ReferencePolicy.DYNAMIC,
			policyOption = ReferencePolicyOption.GREEDY,
			unbind = "removeFactory",
			updated = "updatedFactory",
			target =
				"(|" +
					"( " + EMFNamespaces.EMF_MODEL_CONTENT_TYPE + "=*) " +
					"( " + EMFNamespaces.EMF_MODEL_FILE_EXT + "=*) " +
					"( " + EMFNamespaces.EMF_MODEL_PROTOCOL + "=*) " +
				")")
	public void addFactory(Factory factory, Map<String, Object> properties) {
		bind(factory, properties, false);
	}

	/**
	 * Reacts on changed service properties of a bound factory, e.g. a changed ranking or changed keys.
	 * @param factory the factory whose properties changed
	 * @param properties the new service properties
	 */
	public void updatedFactory(Factory factory, Map<String, Object> properties) {
		synchronized (lock) {
			unbind(properties);
			bind(factory, properties, false);
		}
	}

	/**
	 * Removes a factory. If it was the winner for a key, the runner-up takes its place.
	 * @param factory the factory to be removed
	 * @param properties the service properties
	 */
	public void removeFactory(Factory factory, Map<String, Object> properties) {
		requireNonNull(factory);
		unbind(properties);
	}

	private void bind(Factory factory, Map<String, Object> properties, boolean fallback) {
		requireNonNull(factory);
		requireNonNull(properties);
		Candidate candidate = new Candidate(factory, serviceId(properties), ranking(properties), fallback,
				keys(properties), properties);
		synchronized (lock) {
			Candidate previous = candidatesById.put(candidate.serviceId(), candidate);
			if (previous != null) {
				// a second bind for the same service without an unbind, replace the old entry
				removeFromKeys(previous);
				getPropertyContext().removeSubContext(previous.properties());
			}
			candidate.keys().forEach((kind, keys) -> keys.forEach(key -> {
				List<Candidate> candidates = candidatesByKey.get(kind).computeIfAbsent(key, k -> new ArrayList<>());
				candidates.add(candidate);
				candidates.sort(Candidate.ORDER);
				reportClash(kind, key, candidate, candidates);
				applyWinner(kind, key);
			}));
			getPropertyContext().addSubContext(properties);
			updateRegistrationProperties();
		}
	}

	private void unbind(Map<String, Object> properties) {
		requireNonNull(properties);
		synchronized (lock) {
			Candidate candidate = candidatesById.remove(serviceId(properties));
			if (candidate == null) {
				LOGGER.fine(() -> "Ignoring the removal of an unknown resource factory with service.id "
						+ properties.get(Constants.SERVICE_ID));
				return;
			}
			removeFromKeys(candidate);
			getPropertyContext().removeSubContext(candidate.properties());
			updateRegistrationProperties();
		}
	}

	private void removeFromKeys(Candidate candidate) {
		candidate.keys().forEach((kind, keys) -> keys.forEach(key -> {
			Map<String, List<Candidate>> byKey = candidatesByKey.get(kind);
			List<Candidate> candidates = byKey.get(key);
			if (candidates != null) {
				candidates.remove(candidate);
				if (candidates.isEmpty()) {
					byKey.remove(key);
				}
			}
			applyWinner(kind, key);
		}));
	}

	/**
	 * Writes the current best candidate for the key into the registry, or removes the key if no
	 * candidate is left.
	 */
	private void applyWinner(KeyKind kind, String key) {
		Map<String, Object> factoryMap = factoryMap(kind);
		List<Candidate> candidates = candidatesByKey.get(kind).get(key);
		if (candidates == null || candidates.isEmpty()) {
			factoryMap.remove(key);
		} else {
			factoryMap.put(key, candidates.get(0).factory());
		}
	}

	private void reportClash(KeyKind kind, String key, Candidate added, List<Candidate> candidates) {
		List<Candidate> competitors = candidates.stream()
				.filter(c -> c != added && c.factory() != added.factory())
				.toList();
		if (competitors.isEmpty()) {
			return;
		}
		Candidate winner = candidates.get(0);
		String losers = candidates.stream()
				.filter(c -> c != winner)
				.map(Candidate::describe)
				.collect(Collectors.joining(", "));
		// overriding the built-in fallback is intended and not worth a warning
		boolean onlyFallbackInvolved = added.fallback() || competitors.stream().allMatch(Candidate::fallback);
		Level level = onlyFallbackInvolved ? Level.FINE : Level.WARNING;
		LOGGER.log(level, () -> String.format(
				"Several resource factories claim the %s '%s'. Using %s, ignoring %s. "
						+ "Use service.ranking or distinct keys to make the choice explicit.",
				kind.label, key, winner.describe(), losers));
	}

	private Map<String, Object> factoryMap(KeyKind kind) {
		return switch (kind) {
		case CONTENT_TYPE -> registry.getContentTypeToFactoryMap();
		case FILE_EXTENSION -> registry.getExtensionToFactoryMap();
		case PROTOCOL -> registry.getProtocolToFactoryMap();
		};
	}

	private static Map<KeyKind, Set<String>> keys(Map<String, Object> properties) {
		EMFConfigurator configuration = Converters.standardConverter().convert(properties).to(EMFConfigurator.class);
		Map<KeyKind, Set<String>> keys = new HashMap<>();
		keys.put(KeyKind.CONTENT_TYPE, nonBlank(configuration.contentType()));
		keys.put(KeyKind.FILE_EXTENSION, nonBlank(configuration.fileExtension()));
		keys.put(KeyKind.PROTOCOL, nonBlank(configuration.protocol()));
		return keys;
	}

	/** The annotation defaults to an empty string for missing properties, which is no key */
	private static Set<String> nonBlank(String[] values) {
		return Arrays.stream(values)
				.filter(v -> v != null && !v.isBlank())
				.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	private static long serviceId(Map<String, Object> properties) {
		Object id = properties.get(Constants.SERVICE_ID);
		requireNonNull(id, "The resource factory properties must contain a service.id");
		return id instanceof Number number ? number.longValue() : Long.parseLong(id.toString());
	}

	/** As for service references, a missing or non Integer ranking counts as 0 */
	private static int ranking(Map<String, Object> properties) {
		return properties.get(Constants.SERVICE_RANKING) instanceof Integer ranking ? ranking : 0;
	}
}
