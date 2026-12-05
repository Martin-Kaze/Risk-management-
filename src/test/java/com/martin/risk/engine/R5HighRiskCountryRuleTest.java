package com.martin.risk.engine;

import com.martin.risk.engine.rules.R5HighRiskCountryRule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class R5HighRiskCountryRuleTest {

    private final R5HighRiskCountryRule rule = new R5HighRiskCountryRule();
    private final ClientContext emptyContext = new ClientContext(BigDecimal.ZERO, 0, Set.of(), Set.of());

    private Payment paymentFrom(String country) {
        return new Payment("C1", new BigDecimal("20"), "R-12", country, LocalDateTime.of(2026, 11, 10, 14, 30));
    }

    @Test
    void triggersForCountryInList() {
        assertTrue(rule.matches(paymentFrom("KP"), emptyContext));
    }

    @Test
    void doesNotTriggerForOtherCountry() {
        assertFalse(rule.matches(paymentFrom("LT"), emptyContext));
    }

    @Test
    void engineAddsR5PointsWithoutAnyEngineChange() {
        RiskEngine engine = new RiskEngine(List.of(rule));

        RiskResult result = engine.evaluate(paymentFrom("IR"), emptyContext, RiskProfile.defaults());

        assertEquals(20, result.score());
        assertEquals(List.of(new RuleResult(RuleNr.R5_HIGH_RISK_COUNTRY, 20)), result.triggeredRules());
    }
}
