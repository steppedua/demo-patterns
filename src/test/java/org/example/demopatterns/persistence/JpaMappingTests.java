package org.example.demopatterns.persistence;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.example.demopatterns.ordering.Order;
import org.example.demopatterns.ordering.OrderRepository;
import org.example.demopatterns.outbox.OutboxMessage;
import org.example.demopatterns.outbox.OutboxRepository;
import org.example.demopatterns.shipping.InboxReceipt;
import org.example.demopatterns.shipping.InboxRepository;
import org.example.demopatterns.shipping.Shipment;
import org.example.demopatterns.shipping.ShipmentRepository;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

/** Boots actual ORM mappings and repository query parsing without a database connection. */
class JpaMappingTests {
    static StandardServiceRegistry registry;
    static SessionFactory sessions;

    @BeforeAll
    static void mappings() {
        registry =
                new StandardServiceRegistryBuilder()
                        .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                        .applySetting(
                                "hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                        .applySetting("hibernate.hbm2ddl.auto", "none")
                        .build();
        sessions =
                new MetadataSources(registry)
                        .addAnnotatedClass(Order.class)
                        .addAnnotatedClass(OutboxMessage.class)
                        .addAnnotatedClass(Shipment.class)
                        .addAnnotatedClass(InboxReceipt.class)
                        .buildMetadata()
                        .buildSessionFactory();
    }

    @AfterAll
    static void close() {
        if (sessions != null) sessions.close();
        if (registry != null) StandardServiceRegistryBuilder.destroy(registry);
    }

    @Test
    void allEntitiesHaveValidHibernateMappings() {
        for (Class<?> type :
                new Class<?>[] {
                    Order.class, OutboxMessage.class, Shipment.class, InboxReceipt.class
                }) {
            assertNotNull(sessions.getMetamodel().entity(type));
        }
    }

    @Test
    void springDataCanCreateRepositoriesAndParseDeclaredQueries() {
        try (var entityManager = sessions.createEntityManager()) {
            var factory = new JpaRepositoryFactory(entityManager);
            for (Class<?> repository :
                    new Class<?>[] {
                        OrderRepository.class,
                        OutboxRepository.class,
                        ShipmentRepository.class,
                        InboxRepository.class
                    }) {
                assertDoesNotThrow(() -> factory.getRepository(repository));
            }
        }
    }
}
