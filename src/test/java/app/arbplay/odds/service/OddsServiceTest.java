package app.arbplay.odds.service;

import app.arbplay.odds.client.PropLineClient;
import app.arbplay.odds.client.PropLineParser;
import app.arbplay.odds.config.PropLineProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OddsServiceTest {

    private static PropLineProperties props(List<String> sports) {
        return new PropLineProperties(null, "key", 0, sports, null, null, 0, 0);
    }

    @Test
    void retriesTooManyRequests() throws Exception {
        PropLineClient client = mock(PropLineClient.class);
        when(client.getH2hOdds(anyString()))
                .thenThrow(HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "429", null, null, null))
                .thenReturn(new PropLineClient.OddsResponse(new ObjectMapper().readTree("[]"), 900));
        OddsService service = new OddsService(client, new PropLineParser(), props(List.of("soccer_epl")));

        OddsService.Snapshot snapshot = service.get(true);

        assertThat(snapshot.errors()).isEmpty();
        assertThat(snapshot.dailyRemaining()).isEqualTo(900);
    }

    @Test
    void neverMoreThanTwoRequestsAtOnce() throws Exception {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        PropLineClient client = mock(PropLineClient.class);
        when(client.getH2hOdds(anyString())).thenAnswer(inv -> {
            maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            Thread.sleep(50);
            running.decrementAndGet();
            return new PropLineClient.OddsResponse(new ObjectMapper().readTree("[]"), 900);
        });
        OddsService service = new OddsService(client, new PropLineParser(), props(List.of("a", "b", "c", "d", "e", "f", "g")));

        service.get(true);

        assertThat(maxRunning.get()).isLessThanOrEqualTo(2);
    }
}
