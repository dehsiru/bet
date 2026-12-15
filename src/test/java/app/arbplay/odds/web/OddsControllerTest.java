package app.arbplay.odds.web;

import app.arbplay.odds.model.MatchOdds;
import app.arbplay.odds.service.OddsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OddsControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    OddsService oddsService;

    private static MatchOdds odds(String bk, String title, double home, double draw, double away) {
        Instant start = Instant.now().plusSeconds(3600);
        return new MatchOdds(bk, title, "soccer_epl", "Arsenal", "Chelsea", start, false, "e1",
                Map.of("1", home, "X", draw, "2", away), Instant.now());
    }

    private void stubOdds() {
        OddsService.Snapshot snapshot = new OddsService.Snapshot(List.of(
                odds("stoiximan", "Stoiximan", 2.1, 3.4, 3.6),
                odds("winmasters", "Winmasters", 2.0, 3.5, 3.7),
                odds("pinnacle", "Pinnacle", 2.2, 3.3, 3.5),
                odds("unibet", "Unibet", 1.9, 3.6, 3.4)), List.of(), 900, Instant.now());
        when(oddsService.get(anyBoolean())).thenReturn(snapshot);
        when(oddsService.cachedOnly()).thenReturn(snapshot);
    }

    @Test
    void firstVisitChecksOnlyGreekBookmakers() throws Exception {
        stubOdds();
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-list=\"greek\" value=\"stoiximan\" checked")))
                .andExpect(content().string(containsString("data-list=\"other\" value=\"pinnacle\">")))
                .andExpect(content().string(not(containsString("@ Pinnacle"))));
    }

    @Test
    void appliedSelectionIsUsed() throws Exception {
        stubOdds();
        mvc.perform(get("/").param("bkSel", "true").param("bk", "pinnacle").param("bk", "winmasters").param("bk", "unibet"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-list=\"other\" value=\"pinnacle\" checked")))
                .andExpect(content().string(containsString("@ Pinnacle")))
                .andExpect(content().string(not(containsString("@ Stoiximan"))));
    }

    @Test
    void noneCheckedShowsNoMatches() throws Exception {
        stubOdds();
        mvc.perform(get("/").param("bkSel", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Δεν βρέθηκαν αγώνες")));
    }

    @Test
    void matchPageRenders() throws Exception {
        stubOdds();
        mvc.perform(get("/match").param("id", "e1").param("bookmakers", "stoiximan,winmasters"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Τι κάνει αυτή η σελίδα")));
    }
}
