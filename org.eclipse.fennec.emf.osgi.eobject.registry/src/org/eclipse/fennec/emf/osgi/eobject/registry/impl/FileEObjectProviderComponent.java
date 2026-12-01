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
package org.eclipse.fennec.emf.osgi.eobject.registry.impl;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.emf.osgi.ResourceSetFactory;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.eclipse.fennec.emf.osgi.eobject.registry.EObjectProvider;
import org.eclipse.fennec.emf.osgi.eobject.registry.EObjectRegistryWriter;
import org.eclipse.fennec.emf.osgi.eobject.registry.FileEObjectProvider;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.metatype.annotations.Designate;

/**
 * OSGi wiring of the {@link FileEObjectProvider}: one provider service per factory
 * configuration, published under {@link EObjectProvider} with the configuration's
 * {@code emf.eobject.provider.name} as service property (DS propagates the
 * configuration automatically).
 * <p>
 * A directory walk only attempts the configured {@code file.extensions} (defaulting to
 * {@code xmi}, {@code ecore}, {@code json}, {@code xml}) and never a dotfile, so placeholder and
 * housekeeping files beside the models do not turn every start into a warning with a stack trace.
 * <p>
 * The {@link ResourceSet} comes from the whiteboard-configured
 * {@link ResourceSetFactory} service - never {@code new ResourceSetImpl()} - so files
 * load against the registered models and materialize typed instead of as dynamic
 * EObjects. Every {@link #load(EObjectRegistryWriter)} uses a fresh {@link ResourceSet},
 * so a re-load re-reads the files instead of answering from the resource cache.
 *
 * @author Data In Motion Consulting
 */
@Component(name = "FileEObjectProvider", configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = FileEObjectProviderConfig.class, factory = true)
public class FileEObjectProviderComponent implements EObjectProvider {

	private static final Logger logger = Logger.getLogger(FileEObjectProviderComponent.class.getName());

	private final ResourceSetFactory resourceSetFactory;
	private final String providerName;
	private final List<Path> locations;
	private final BiFunction<Resource, EObject, String> keyFunction;
	private final Collection<String> fileExtensions;
	private final Set<String> requiredNsUris;
	private final CopyOnWriteArrayList<ServiceReference<EPackage>> ePackages = new CopyOnWriteArrayList<>();
	/** Completes when every required nsURI is registered; completed at once when none are required. */
	private final CompletableFuture<Void> modelsAvailable = new CompletableFuture<>();

	@Activate
	public FileEObjectProviderComponent(@Reference ResourceSetFactory resourceSetFactory,
			FileEObjectProviderConfig config) {
		this.resourceSetFactory = Objects.requireNonNull(resourceSetFactory, "resourceSetFactory");
		Objects.requireNonNull(config, "config");
		if (config.emf_eobject_provider_name() == null || config.emf_eobject_provider_name().isBlank()) {
			throw new IllegalArgumentException("FileEObjectProvider configuration requires a non-blank provider name");
		}
		providerName = config.emf_eobject_provider_name();
		locations = config.locations() == null ? List.of()
				: Arrays.stream(config.locations()).map(Path::of).toList();
		keyFunction = config.key_feature() == null || config.key_feature().isBlank()
				? FileEObjectProvider.uriFragmentKeys()
				: FileEObjectProvider.featureKeys(config.key_feature());
		// an absent property leaves the annotation default in place; an explicitly empty list is the
		// documented opt-out that attempts every file again
		fileExtensions = config.file_extensions() == null ? FileEObjectProvider.DEFAULT_FILE_EXTENSIONS
				: Arrays.asList(config.file_extensions());
		requiredNsUris = nonBlank(config.required_nsuris());
		if (requiredNsUris.isEmpty()) {
			modelsAvailable.complete(null);
		}
	}

	private static Set<String> nonBlank(String[] values) {
		if (values == null) {
			return Set.of();
		}
		Set<String> result = new LinkedHashSet<>();
		for (String value : values) {
			if (value != null && !value.isBlank()) {
				result.add(value.trim());
			}
		}
		return Set.copyOf(result);
	}

	/**
	 * Releases a registry that is still waiting for the gate, instead of leaving it blocked in
	 * {@code join()} - which is not interruptible - until its own shutdown timeout expires.
	 */
	@Deactivate
	void deactivate() {
		if (modelsAvailable.isDone()) {
			return;
		}
		modelsAvailable.completeExceptionally(
				new CancellationException("File provider " + providerName + " was deactivated while waiting for "
						+ missingNsUris() + " - the load never ran"));
	}

	/**
	 * Whiteboard of the registered models, kept as {@link ServiceReference}s: the gate only reads
	 * the {@link EMFNamespaces#EMF_MODEL_NSURI} service property, so the {@link EPackage} services
	 * are never dereferenced here (OSGi Cmpn 112.3.8 - a {@code ServiceReference} event method
	 * examines the properties without activating the service). A dynamic reference with multiple
	 * cardinality binds new target services as they appear even under the default reluctant policy
	 * option (112.3.7), which is what lets a model bundle that starts late still open the gate.
	 *
	 * @param reference the reference of the registered {@link EPackage} service
	 */
	@Reference(name = "ePackage", service = EPackage.class, cardinality = ReferenceCardinality.MULTIPLE,
			policy = ReferencePolicy.DYNAMIC, unbind = "removeEPackage")
	void addEPackage(ServiceReference<EPackage> reference) {
		if (modelsAvailable.isDone()) {
			// no gate configured, or it is open already: there is nothing left to watch for, and a
			// provider has no business holding on to every EPackage service in the framework
			return;
		}
		ePackages.add(reference);
		Set<String> missing = missingNsUris();
		if (missing.isEmpty()) {
			logger.info(() -> String.format("Provider %s: every required EPackage %s is registered - loading now",
					providerName, requiredNsUris));
			modelsAvailable.complete(null);
			ePackages.clear();
		} else {
			logger.fine(() -> String.format("Provider %s: still waiting for %s", providerName, missing));
		}
	}

	/**
	 * @param reference the reference of the departing {@link EPackage} service
	 */
	void removeEPackage(ServiceReference<EPackage> reference) {
		ePackages.remove(reference);
	}

	/** The required nsURIs no registered {@link EPackage} service currently provides. */
	private Set<String> missingNsUris() {
		Set<String> missing = new LinkedHashSet<>(requiredNsUris);
		ePackages.forEach(reference -> missing.remove(nsUriOf(reference)));
		return missing;
	}

	private static String nsUriOf(ServiceReference<EPackage> reference) {
		Object value = reference.getProperty(EMFNamespaces.EMF_MODEL_NSURI);
		return value instanceof String nsUri ? nsUri : null;
	}

	/**
	 * {@inheritDoc}
	 * <p>
	 * The returned future completes only once the gate is open, so a registry that pulls this
	 * provider publishes its services with the file content rather than without it. The load runs
	 * asynchronously on purpose: the gate is opened from the thread that registers the last missing
	 * EPackage service - SCR's - and reading files must not happen there.
	 */
	@Override
	public CompletableFuture<Void> load(EObjectRegistryWriter writer) {
		Objects.requireNonNull(writer, "writer");
		if (!modelsAvailable.isDone()) {
			logger.info(() -> String.format(
					"Provider %s: holding the load of %s until the EPackages %s are registered", providerName,
					locations, missingNsUris()));
		}
		return modelsAvailable.thenComposeAsync(ignored -> new FileEObjectProvider(providerName,
				resourceSetFactory.createResourceSet(), locations, keyFunction, fileExtensions).load(writer));
	}
}
