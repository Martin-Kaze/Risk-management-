package com.martin.risk.engine.rules;

import com.martin.risk.engine.ClientContext;
import com.martin.risk.engine.Payment;
import com.martin.risk.engine.RiskRule;
import com.martin.risk.engine.RuleNr;
import org.springframework.stereotype.Component;

import java.util.Set;

// R5: payment comes from a high-risk country (list based on FATF "call for action": North Korea, Iran, Myanmar).
// Added in Part III as the maintainability experiment: new class only, RiskEngine and R1-R4 unchanged.
@Component
public class R5HighRiskCountryRule implements RiskRule {

    private static final Set<String> HIGH_RISK_COUNTRIES = Set.of("KP", "IR", "MM");

    @Override
    public RuleNr code() {
        return RuleNr.R5_HIGH_RISK_COUNTRY;
    }

    @Override
    public boolean matches(Payment payment, ClientContext ctx) {
        return HIGH_RISK_COUNTRIES.contains(payment.countryOrigin());
    }
}
