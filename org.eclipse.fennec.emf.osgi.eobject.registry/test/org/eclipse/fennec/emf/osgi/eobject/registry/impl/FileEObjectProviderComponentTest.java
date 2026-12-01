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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.annotation.Annotation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.emf.osgi.ResourceSetFactory;
import org.eclipse.fennec.emf.osgi.eobject.registry.EObjectRegistries;
import org.eclipse.fennec.emf.osgi.eobject.registry.EObjectRegistryWriter;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.framework.ServiceReference;

/**
 * The DS wiring of the file provider: ResourceSet per load from the factory, key
 * strategy switching via configuration.
 */
public class FileEObjectProviderComponentTest {

	private static final String NS_URI = "http://fennec.eclipse.org/test/library/1.0";

	@TempDir
	Path tempDir;

	private EPackage libraryPackage;
	private EClass libraryClass;
	private EAttribute nameAttribute;
	private final ResourceSetFactory resourceSetFactory = this::resourceSet;
	private int createdResourceSets;
	/** Whether the model bundle carrying {@link #NS_URI} has started yet. */
	private boolean libraryPackageRegistered = true;

	@BeforeEach
	public void setUp() {
		libraryPackage = EcoreFactory.eINSTANCE.createEPackage();
		libraryPackage.setName("library");
		libraryPackage.setNsPrefix("lib");
		libraryPackage.setNsURI(NS_URI);
		libraryClass = EcoreFactory.eINSTANCE.createEClass();
		libraryClass.setName("Library");
		nameAttribute = EcoreFactory.eINSTANCE.createEAttribute();
		nameAttribute.setName("name");
		nameAttribute.setEType(EcorePackage.Literals.ESTRING);
		libraryClass.getEStructuralFeatures().add(nameAttribute);
		libraryPackage.getEClassifiers().add(libraryClass);
	}

	private ResourceSet resourceSet() {
		createdResourceSets++;
		ResourceSet resourceSet = fullyConfiguredResourceSet();
		if (!libraryPackageRegistered) {
			// the model bundle has not started yet: exactly what the factory hands out before the
			// EPackage service exists - a load against it fails with a PackageNotFoundException
			resourceSet.getPackageRegistry().remove(NS_URI);
		}
		return resourceSet;
	}

	private ResourceSet fullyConfiguredResourceSet() {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().put("*", new XMIResourceFactoryImpl());
		resourceSet.getPackageRegistry().put(NS_URI, libraryPackage);
		return resourceSet;
	}

	/**
	 * Asserts that the gate holds: the load neither completes nor touches the files. An ungated
	 * load is a handful of milliseconds, so the wait is what tells the two apart - {@code isDone()}
	 * alone would pass before an ungated load had even been scheduled.
	 */
	private void assertHeldBack(CompletableFuture<Void> load, EObjectRegistryWriter writer) {
		int createdBefore = createdResourceSets;
		assertThatExceptionOfType(TimeoutException.class)
				.as("the load must not run while a required EPackage is missing")
				.isThrownBy(() -> load.get(500, TimeUnit.MILLISECONDS));
		assertThat(writer.getRegistry().entries()).isEmpty();
		assertThat(createdResourceSets).as("a held back load must not even ask for a ResourceSet")
				.isEqualTo(createdBefore);
	}

	@SuppressWarnings("unchecked")
	private static ServiceReference<EPackage> ePackageService(String nsUri) {
		ServiceReference<EPackage> reference = mock(ServiceReference.class);
		when(reference.getProperty(EMFNamespaces.EMF_MODEL_NSURI)).thenReturn(nsUri);
		return reference;
	}

	private FileEObjectProviderConfig config(String name, String keyFeature, String... locations) {
		return config(name, keyFeature, DEFAULT_EXTENSIONS, locations);
	}

	private FileEObjectProviderConfig gatedConfig(String name, String[] requiredNsUris, String... locations) {
		return config(name, "name", DEFAULT_EXTENSIONS, requiredNsUris, locations);
	}

	/** The annotation default of {@code file.extensions}, which DS applies when the property is absent. */
	private static final String[] DEFAULT_EXTENSIONS = { "xmi", "ecore", "json", "xml" };

	private FileEObjectProviderConfig config(String name, String keyFeature, String[] fileExtensions,
			String... locations) {
		return config(name, keyFeature, fileExtensions, new String[0], locations);
	}

	private FileEObjectProviderConfig config(String name, String keyFeature, String[] fileExtensions,
			String[] requiredNsUris, String... locations) {
		return new FileEObjectProviderConfig() {
			@Override
			public Class<? extends Annotation> annotationType() {
				return FileEObjectProviderConfig.class;
			}

			@Override
			public String emf_eobject_provider_name() {
				return name;
			}

			@Override
			public String[] locations() {
				return locations;
			}

			@Override
			public String key_feature() {
				return keyFeature;
			}

			@Override
			public String[] file_extensions() {
				return fileExtensions;
			}

			@Override
			public String[] required_nsuris() {
				return requiredNsUris;
			}
		};
	}

	private Path writeFixture(String fileName, String libraryName) throws Exception {
		Path file = tempDir.resolve(fileName);
		Resource resource = fullyConfiguredResourceSet()
				.createResource(URI.createFileURI(file.toAbsolutePath().toString()));
		EObject library = EcoreUtil.create(libraryClass);
		library.eSet(nameAttribute, libraryName);
		resource.getContents().add(library);
		resource.save(Map.of());
		return file;
	}

	@Test
	public void testBlankProviderNameIsRejected() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new FileEObjectProviderComponent(resourceSetFactory, config("", "")));
	}

	@Test
	public void testLoadsThroughTheResourceSetFactoryWithFeatureKeys() throws Exception {
		writeFixture("libs.xmi", "central");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				config("my-files", "name", tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		component.load(writer).join();

		assertThat(writer.getRegistry().get("central")).isPresent();
		assertThat(writer.getRegistry().getEntry("central").orElseThrow().source()).isEqualTo("my-files");
	}

	@Test
	public void testDefaultKeysAndFreshResourceSetPerLoad() throws Exception {
		writeFixture("libs.xmi", "central");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				config("my-files", "", tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");
		int before = createdResourceSets;

		component.load(writer).join();
		component.load(writer).join();

		assertThat(writer.getRegistry().getEntry("libs.xmi#/")).isPresent();
		assertThat(createdResourceSets - before)
				.as("each load pass must use a fresh ResourceSet - a cached one would never re-read changed files")
				.isEqualTo(2);
	}

	@Test
	public void testDefaultExtensionsKeepPlaceholderFilesOutOfTheLoad() throws Exception {
		writeFixture("libs.xmi", "central");
		// loadable content behind a non-model extension: only the allow-list keeps it out, so this
		// asserts the default really reaches the walk instead of the walk taking everything
		writeFixture("README.md", "readme");
		Files.writeString(tempDir.resolve(".keep"), "");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				config("my-files", "name", tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		component.load(writer).join();

		assertThat(writer.getRegistry().entries()).hasSize(1);
		assertThat(writer.getRegistry().get("central")).isPresent();
		assertThat(writer.getRegistry().get("readme")).isEmpty();
	}

	@Test
	public void testConfiguredExtensionsAreApplied() throws Exception {
		writeFixture("mapping.conf", "configured");
		writeFixture("libs.xmi", "central");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				config("my-files", "name", new String[] { "conf" }, tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		component.load(writer).join();

		assertThat(writer.getRegistry().get("configured")).isPresent();
		assertThat(writer.getRegistry().get("central")).isEmpty();
	}

	@Test
	public void testEmptyExtensionsConfigurationAttemptsEveryFile() throws Exception {
		writeFixture("mapping.conf", "configured");
		writeFixture("libs.xmi", "central");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				config("my-files", "name", new String[0], tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		component.load(writer).join();

		assertThat(writer.getRegistry().get("configured")).isPresent();
		assertThat(writer.getRegistry().get("central")).isPresent();
	}

	@Test
	public void testWaitsForARequiredEPackageBeforeLoading() throws Exception {
		writeFixture("libs.xmi", "central");
		// the model bundle has not started yet - the state issue #142 reproduces
		libraryPackageRegistered = false;
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				gatedConfig("my-files", new String[] { NS_URI }, tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		CompletableFuture<Void> load = component.load(writer);

		assertHeldBack(load, writer);

		// the bundle carrying the model starts
		libraryPackageRegistered = true;
		component.addEPackage(ePackageService(NS_URI));

		load.get(5, TimeUnit.SECONDS);
		assertThat(writer.getRegistry().get("central"))
				.as("once the required EPackage is registered the files must be read, not lost until a restart")
				.isPresent();
	}

	@Test
	public void testLoadsImmediatelyWhenEveryRequiredEPackageIsAlreadyRegistered() throws Exception {
		writeFixture("libs.xmi", "central");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				gatedConfig("my-files", new String[] { NS_URI }, tempDir.toString()));
		// SCR binds the already present services before the component is used
		component.addEPackage(ePackageService(NS_URI));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		component.load(writer).get(5, TimeUnit.SECONDS);

		assertThat(writer.getRegistry().get("central")).isPresent();
	}

	@Test
	public void testGateStaysClosedUntilTheLastRequiredEPackageArrives() throws Exception {
		writeFixture("libs.xmi", "central");
		libraryPackageRegistered = false;
		String otherNsUri = "http://fennec.eclipse.org/test/other/1.0";
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				gatedConfig("my-files", new String[] { NS_URI, otherNsUri }, tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		CompletableFuture<Void> load = component.load(writer);
		component.addEPackage(ePackageService(NS_URI));

		assertHeldBack(load, writer);

		libraryPackageRegistered = true;
		component.addEPackage(ePackageService(otherNsUri));

		load.get(5, TimeUnit.SECONDS);
		assertThat(writer.getRegistry().get("central")).isPresent();
	}

	@Test
	public void testAnEPackageThatLeftAgainIsNoLongerCountedTowardsTheGate() throws Exception {
		writeFixture("libs.xmi", "central");
		libraryPackageRegistered = false;
		String otherNsUri = "http://fennec.eclipse.org/test/other/1.0";
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				gatedConfig("my-files", new String[] { NS_URI, otherNsUri }, tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");
		ServiceReference<EPackage> library = ePackageService(NS_URI);

		CompletableFuture<Void> load = component.load(writer);
		// the first model is uninstalled again before the second one ever shows up
		component.addEPackage(library);
		component.removeEPackage(library);
		component.addEPackage(ePackageService(otherNsUri));

		assertHeldBack(load, writer);
	}

	@Test
	public void testAnUnrelatedEPackageDoesNotOpenTheGate() throws Exception {
		writeFixture("libs.xmi", "central");
		libraryPackageRegistered = false;
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				gatedConfig("my-files", new String[] { NS_URI }, tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		CompletableFuture<Void> load = component.load(writer);
		component.addEPackage(ePackageService("http://fennec.eclipse.org/test/other/1.0"));

		assertHeldBack(load, writer);
	}

	@Test
	public void testNoRequiredNsUrisKeepsTheImmediateLoad() throws Exception {
		writeFixture("libs.xmi", "central");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				gatedConfig("my-files", new String[0], tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		component.load(writer).get(5, TimeUnit.SECONDS);

		assertThat(writer.getRegistry().get("central")).isPresent();
	}

	@Test
	public void testDeactivationReleasesAWaitingRegistry() throws Exception {
		writeFixture("libs.xmi", "central");
		libraryPackageRegistered = false;
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				gatedConfig("my-files", new String[] { NS_URI }, tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");

		CompletableFuture<Void> load = component.load(writer);
		component.deactivate();

		assertThat(load).as("a registry waiting on the gate must not block a shutdown")
				.isCompletedExceptionally();
		assertThatExceptionOfType(CompletionException.class).isThrownBy(load::join)
				.withCauseInstanceOf(CancellationException.class);
	}

	@Test
	public void testReloadAfterFileRemovalDropsTheEntry() throws Exception {
		Path file = writeFixture("libs.xmi", "central");
		FileEObjectProviderComponent component = new FileEObjectProviderComponent(resourceSetFactory,
				config("my-files", "name", tempDir.toString()));
		EObjectRegistryWriter writer = EObjectRegistries.createRegistry("test");
		component.load(writer).join();
		assertThat(writer.getRegistry().get("central")).isPresent();

		Files.delete(file);
		component.load(writer).join();

		assertThat(writer.getRegistry().get("central")).isEmpty();
	}
}
