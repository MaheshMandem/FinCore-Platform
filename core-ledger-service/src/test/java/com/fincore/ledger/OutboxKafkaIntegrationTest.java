package com.fincore.ledger;

import com.fincore.ledger.api.dto.LedgerDtos.AccountResponse;
import com.fincore.ledger.api.dto.LedgerDtos.CashActionRequest;
import com.fincore.ledger.api.dto.LedgerDtos.CreateAccountRequest;
import com.fincore.ledger.api.dto.LedgerDtos.TransactionReceipt;
import com.fincore.ledger.domain.OutboxEvent;
import com.fincore.ledger.messaging.OutboxPublisher;
import com.fincore.ledger.repository.OutboxEventRepository;
import com.fincore.ledger.service.AccountService;
import com.fincore.ledger.service.TransferService;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "fincore.kafka.enabled=true",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@EmbeddedKafka(partitions = 1, topics = { "ledger.events" })
class OutboxKafkaIntegrationTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransferService transferService;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Test
    void outboxPublisherForwardsLedgerEventsToKafkaAndMarksPublished() {
        Map<String, Object> consumerProps = KafkaTestUtils.consumerProps("outbox-test-group", "true", embeddedKafkaBroker);
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                consumerProps, new StringDeserializer(), new StringDeserializer()).createConsumer();
        embeddedKafkaBroker.consumeFromAnEmbeddedTopic(consumer, "ledger.events");

        AccountResponse wallet = accountService.openWallet(new CreateAccountRequest("Kafka User", "INR"));
        TransactionReceipt receipt = transferService.deposit(
                "kafka-dep-" + UUID.randomUUID(),
                new CashActionRequest(wallet.id(), new BigDecimal("500.00"), "Kafka outbox test")
        );

        outboxPublisher.publishPendingEvents();

        List<OutboxEvent> events = outboxEventRepository.findByAggregateId(receipt.journalEntryId());
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getStatus()).isEqualTo("PUBLISHED");

        ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer, "ledger.events", Duration.ofSeconds(10));
        assertThat(record.value()).contains(receipt.journalEntryId());
        consumer.close();
    }
}
