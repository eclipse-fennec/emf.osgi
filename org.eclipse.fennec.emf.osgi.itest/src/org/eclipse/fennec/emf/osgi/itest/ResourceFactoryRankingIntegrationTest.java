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
package org.eclipse.fennec.emf.osgi.itest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.Resource.Factory;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceFactoryImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.fennec.emf.osgi.ResourceSetFactory;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;
import org.osgi.test.junit5.context.BundleContextExtension;
import org.osgi.test.junit5.service.ServiceExtension;

/**
 * Tests that the resource factory whiteboard chooses between factory services claiming the same key by
 * {@code service.ranking} and {@code service.id}, independent of the registration order, and restores
 * the runner-up when the winner goes away, see issue #140.
 */
@ExtendWith(BundleContextExtension.class)
@ExtendWith(ServiceExtension.class)
public class ResourceFactoryRankingIntegrationTest {

	private static final String EXT = "rankingtest";
	private static final URI RESOURCE_URI = URI.createURI("test." + EXT);

	@InjectBundleContext
	BundleContext bc;

	private final List<ServiceRegistration<Factory>> registrations = new ArrayList<>();

	@AfterEach
	void unregister() {
		registrations.forEach(r -> {
			try {
				r.unregister();
			} catch (IllegalStateException e) {
				// already unregistered by the test
			}
		});
	}

	@Test
	public void higherRankingRegisteredFirstKeepsTheKey(@InjectService ResourceSetFactory rsf) {
		register(new NamedFactory("ranked"), EXT, 10);
		register(new NamedFactory("late"), EXT, 0);

		assertEquals("ranked", createdBy(rsf.createResourceSet()));
	}

	@Test
	public void higherRankingRegisteredLastTakesTheKey(@InjectService ResourceSetFactory rsf) {
		register(new NamedFactory("early"), EXT, 0);
		register(new NamedFactory("ranked"), EXT, 10);

		assertEquals("ranked", createdBy(rsf.createResourceSet()));
	}

	@Test
	public void runnerUpIsRestoredWhenTheWinnerGoes(@InjectService ResourceSetFactory rsf) {
		ServiceRegistration<Factory> winner = register(new NamedFactory("winner"), EXT, 10);
		register(new NamedFactory("runnerUp"), EXT, 5);
		register(new NamedFactory("last"), EXT, 0);
		ResourceSet resourceSet = rsf.createResourceSet();
		assertEquals("winner", createdBy(resourceSet));

		winner.unregister();

		assertEquals("runnerUp", createdBy(resourceSet));
	}

	@Test
	public void losingFactoryCannotRemoveTheWinner(@InjectService ResourceSetFactory rsf) {
		register(new NamedFactory("winner"), EXT, 10);
		ServiceRegistration<Factory> loser = register(new NamedFactory("loser"), EXT, 0);
		ResourceSet resourceSet = rsf.createResourceSet();

		loser.unregister();

		assertEquals("winner", createdBy(resourceSet));
	}

	@Test
	public void keyIsGoneWithTheLastFactory(@InjectService ResourceSetFactory rsf) {
		ServiceRegistration<Factory> only = register(new NamedFactory("only"), EXT, 0);
		ResourceSet resourceSet = rsf.createResourceSet();
		assertEquals("only", createdBy(resourceSet));

		only.unregister();

		assertNull(resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().get(EXT));
	}

	@Test
	public void changedRankingChangesTheWinner(@InjectService ResourceSetFactory rsf) {
		register(new NamedFactory("incumbent"), EXT, 10);
		ServiceRegistration<Factory> challenger = register(new NamedFactory("challenger"), EXT, 0);
		ResourceSet resourceSet = rsf.createResourceSet();
		assertEquals("incumbent", createdBy(resourceSet));

		challenger.setProperties(properties("challenger", EXT, 20));

		assertEquals("challenger", createdBy(resourceSet));
	}

	@Test
	public void factoryServiceOverridesTheBuiltInXmlFactory(@InjectService ResourceSetFactory rsf) {
		NamedFactory xml = new NamedFactory("xml");
		ResourceSet resourceSet = rsf.createResourceSet();
		Object builtIn = resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().get("xml");
		assertEquals("FennecXMLResourceFactory", builtIn.getClass().getSimpleName());

		ServiceRegistration<Factory> registration = register(xml, "xml", Integer.MIN_VALUE);
		assertSame(xml, resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().get("xml"));

		registration.unregister();
		assertSame(builtIn, resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().get("xml"));
	}

	private ServiceRegistration<Factory> register(NamedFactory factory, String extension, int ranking) {
		ServiceRegistration<Factory> registration = bc.registerService(Factory.class, factory,
				properties(factory.name, extension, ranking));
		registrations.add(registration);
		return registration;
	}

	private static Dictionary<String, Object> properties(String name, String extension, int ranking) {
		Dictionary<String, Object> properties = new Hashtable<>();
		properties.put(EMFNamespaces.EMF_CONFIGURATOR_NAME, "ranking-" + name);
		properties.put(EMFNamespaces.EMF_MODEL_FILE_EXT, new String[] { extension });
		properties.put(Constants.SERVICE_RANKING, Integer.valueOf(ranking));
		return properties;
	}

	private static String createdBy(ResourceSet resourceSet) {
		Resource resource = resourceSet.createResource(RESOURCE_URI);
		return assertInstanceOf(NamedResource.class, resource).createdBy;
	}

	private static final class NamedFactory extends ResourceFactoryImpl {

		private final String name;

		NamedFactory(String name) {
			this.name = name;
		}

		@Override
		public Resource createResource(URI uri) {
			return new NamedResource(uri, name);
		}
	}

	private static final class NamedResource extends ResourceImpl {

		private final String createdBy;

		NamedResource(URI uri, String createdBy) {
			super(uri);
			this.createdBy = createdBy;
		}
	}
}
