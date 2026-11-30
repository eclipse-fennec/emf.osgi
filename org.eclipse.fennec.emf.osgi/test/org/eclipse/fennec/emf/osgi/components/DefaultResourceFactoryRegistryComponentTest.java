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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource.Factory;
import org.eclipse.emf.ecore.resource.Resource.Factory.Registry;
import org.eclipse.emf.ecore.resource.impl.ResourceFactoryImpl;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.eclipse.fennec.emf.osgi.ecore.FennecXMLResourceFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;

/**
 * Tests how the {@link DefaultResourceFactoryRegistryComponent} chooses between factories that claim
 * the same key, see issue #140.
 */
class DefaultResourceFactoryRegistryComponentTest {

	private static final String EXT = "jsonschema";

	private final Factory first = new ResourceFactoryImpl();
	private final Factory second = new ResourceFactoryImpl();
	private final Factory third = new ResourceFactoryImpl();

	@SuppressWarnings("unchecked")
	private final ServiceRegistration<Registry> registration = mock(ServiceRegistration.class);

	private final Logger logger = Logger.getLogger(DefaultResourceFactoryRegistryComponent.class.getName());
	private final List<LogRecord> records = new ArrayList<>();
	private final Handler handler = new Handler() {
		@Override
		public void publish(LogRecord logRecord) {
			records.add(logRecord);
		}

		@Override
		public void flush() {
			// nothing to flush
		}

		@Override
		public void close() {
			// nothing to close
		}
	};

	private DefaultResourceFactoryRegistryComponent component;
	private Registry registry;
	private Level previousLevel;

	@BeforeEach
	void setUp() {
		previousLevel = logger.getLevel();
		logger.setLevel(Level.ALL);
		logger.addHandler(handler);

		BundleContext bundleContext = mock(BundleContext.class);
		when(bundleContext.getBundles()).thenReturn(new Bundle[0]);
		when(bundleContext.registerService(eq(Registry.class), any(Registry.class), any())).thenReturn(registration);
		component = new DefaultResourceFactoryRegistryComponent(bundleContext, new EPackageRegistryImpl());

		ArgumentCaptor<Registry> captor = ArgumentCaptor.forClass(Registry.class);
		verify(bundleContext).registerService(eq(Registry.class), captor.capture(), any());
		registry = captor.getValue();
	}

	@AfterEach
	void tearDown() {
		logger.removeHandler(handler);
		logger.setLevel(previousLevel);
	}

	@Test
	void higherRankingWinsWhenBoundFirst() {
		component.addFactory(first, extension(1, 10));
		component.addFactory(second, extension(2, 0));

		assertSame(first, extensionFactory());
	}

	@Test
	void higherRankingWinsWhenBoundLast() {
		component.addFactory(second, extension(2, 0));
		component.addFactory(first, extension(1, 10));

		assertSame(first, extensionFactory());
	}

	@Test
	void lowerServiceIdWinsOnEqualRanking() {
		component.addFactory(second, extension(2, 0));
		component.addFactory(first, extension(1, 0));

		assertSame(first, extensionFactory());
	}

	@Test
	void missingOrInvalidRankingCountsAsZero() {
		Map<String, Object> invalid = extension(1, 0);
		invalid.put(Constants.SERVICE_RANKING, "100");
		component.addFactory(first, invalid);
		component.addFactory(second, extension(2, 1));

		assertSame(second, extensionFactory());
	}

	@Test
	void runnerUpTakesOverWhenTheWinnerGoes() {
		Map<String, Object> winner = extension(1, 10);
		component.addFactory(first, winner);
		component.addFactory(second, extension(2, 5));
		component.addFactory(third, extension(3, 0));

		component.removeFactory(first, winner);

		assertSame(second, extensionFactory());
	}

	@Test
	void loserCannotRemoveTheWinner() {
		Map<String, Object> loser = extension(2, 0);
		component.addFactory(first, extension(1, 10));
		component.addFactory(second, loser);

		component.removeFactory(second, loser);

		assertSame(first, extensionFactory());
	}

	@Test
	void keyIsRemovedWithTheLastCandidate() {
		Map<String, Object> properties = extension(1, 0);
		component.addFactory(first, properties);

		component.removeFactory(first, properties);

		assertFalse(registry.getExtensionToFactoryMap().containsKey(EXT));
	}

	@Test
	void unknownRemovalIsIgnored() {
		component.addFactory(first, extension(1, 0));

		component.removeFactory(second, extension(2, 0));

		assertSame(first, extensionFactory());
	}

	@Test
	void updatedRankingChangesTheWinner() {
		component.addFactory(first, extension(1, 10));
		component.addFactory(second, extension(2, 0));

		component.updatedFactory(second, extension(2, 20));

		assertSame(second, extensionFactory());
	}

	@Test
	void updatedKeysMoveTheFactory() {
		component.addFactory(first, extension(1, 0));

		Map<String, Object> moved = properties(1, 0);
		moved.put(EMFNamespaces.EMF_MODEL_FILE_EXT, new String[] { "other" });
		component.updatedFactory(first, moved);

		assertFalse(registry.getExtensionToFactoryMap().containsKey(EXT));
		assertSame(first, registry.getExtensionToFactoryMap().get("other"));
	}

	@Test
	void eachKeyKindIsResolvedOnItsOwn() {
		Map<String, Object> all = properties(1, 10);
		all.put(EMFNamespaces.EMF_MODEL_CONTENT_TYPE, new String[] { "application/foo" });
		all.put(EMFNamespaces.EMF_MODEL_PROTOCOL, new String[] { "foo" });
		component.addFactory(first, all);
		Map<String, Object> challenger = properties(2, 0);
		challenger.put(EMFNamespaces.EMF_MODEL_CONTENT_TYPE, new String[] { "application/foo" });
		challenger.put(EMFNamespaces.EMF_MODEL_PROTOCOL, new String[] { "bar" });
		component.addFactory(second, challenger);

		assertSame(first, registry.getContentTypeToFactoryMap().get("application/foo"));
		assertSame(first, registry.getProtocolToFactoryMap().get("foo"));
		assertSame(second, registry.getProtocolToFactoryMap().get("bar"));
	}

	@Test
	void missingKeyKindsRegisterNoEmptyKey() {
		component.addFactory(first, extension(1, 0));

		assertFalse(registry.getContentTypeToFactoryMap().containsKey(""));
		assertFalse(registry.getProtocolToFactoryMap().containsKey(""));
	}

	@Test
	void clashIsLoggedAsWarning() {
		component.addFactory(first, extension(1, 10));
		component.addFactory(second, extension(2, 0));

		List<LogRecord> warnings = records.stream().filter(r -> r.getLevel() == Level.WARNING).toList();
		assertEquals(1, warnings.size());
		String message = warnings.get(0).getMessage();
		assertTrue(message.contains("'" + EXT + "'"), message);
		assertTrue(message.contains("service.id=1"), message);
		assertTrue(message.contains("service.id=2"), message);
	}

	@Test
	void noWarningWithoutClash() {
		component.addFactory(first, extension(1, 0));

		assertTrue(records.stream().noneMatch(r -> r.getLevel() == Level.WARNING));
	}

	@Test
	void factoryServiceOverridesTheBuiltInXmlFactory() {
		assertInstanceOf(FennecXMLResourceFactory.class, registry.getExtensionToFactoryMap().get("xml"));

		Map<String, Object> xml = properties(1, Integer.MIN_VALUE);
		xml.put(EMFNamespaces.EMF_MODEL_FILE_EXT, new String[] { "xml" });
		component.addFactory(first, xml);

		assertSame(first, registry.getExtensionToFactoryMap().get("xml"));
		assertTrue(records.stream().noneMatch(r -> r.getLevel() == Level.WARNING));

		component.removeFactory(first, xml);

		assertInstanceOf(FennecXMLResourceFactory.class, registry.getExtensionToFactoryMap().get("xml"));
	}

	@Test
	void serviceKeepsAdvertisingEveryClaimedKey() {
		Map<String, Object> other = properties(2, 0);
		other.put(EMFNamespaces.EMF_MODEL_FILE_EXT, new String[] { "other" });
		component.addFactory(first, extension(1, 0));
		component.addFactory(second, other);

		String[] extensions = (String[]) component.getDictionary().get(EMFNamespaces.EMF_MODEL_FILE_EXT);
		assertTrue(List.of(extensions).containsAll(List.of(EXT, "other", "xml")));
	}

	private Object extensionFactory() {
		return registry.getExtensionToFactoryMap().get(EXT);
	}

	private static Map<String, Object> extension(long serviceId, int ranking) {
		Map<String, Object> properties = properties(serviceId, ranking);
		properties.put(EMFNamespaces.EMF_MODEL_FILE_EXT, new String[] { EXT });
		return properties;
	}

	private static Map<String, Object> properties(long serviceId, int ranking) {
		Map<String, Object> properties = new HashMap<>();
		properties.put(Constants.SERVICE_ID, Long.valueOf(serviceId));
		properties.put(Constants.SERVICE_RANKING, Integer.valueOf(ranking));
		properties.put(EMFNamespaces.EMF_CONFIGURATOR_NAME, "factory" + serviceId);
		return properties;
	}
}
