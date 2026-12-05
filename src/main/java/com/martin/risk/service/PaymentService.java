package com.martin.risk.service;

import com.martin.risk.api.PaymentRequest;
import com.martin.risk.api.PaymentResponse;
import com.martin.risk.api.PaymentView;
import com.martin.risk.api.ReviewRequest;
import com.martin.risk.data.ApiKey;
import com.martin.risk.data.Organization;
import com.martin.risk.data.OrganizationRepository;
import com.martin.risk.data.PaymentRecord;
import com.martin.risk.data.PaymentRecordRepository;
import com.martin.risk.data.Role;
import com.martin.risk.engine.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {
    private final AccessService access;
    private final OrganizationRepository organizations;
    private final PaymentRecordRepository payments;
    private final ClientContextService contextService;
    private final CurrencyConverter converter;
    private final RiskEngine riskEngine;

    public PaymentService(AccessService access, OrganizationRepository organization, PaymentRecordRepository payments, ClientContextService contextService, CurrencyConverter converter, RiskEngine riskEngine) {
        this.access = access;
        this.organizations = organization;
        this.payments = payments;
        this.contextService = contextService;
        this.converter = converter;
        this.riskEngine = riskEngine;
    }

    public PaymentResponse evaluate (String apiKey, PaymentRequest request){
        ApiKey key = access.authenticate(apiKey);
        Organization org = organizations.findById(key.getOrganizationId()).orElseThrow(UnauthorizedException::new);
        Payment payment = new Payment(request.clientId(), converter.toEur(request.amount(), request.currency()),
                                request.recipientId(), request.country(), request.timestamp());

        ClientContext ctx = contextService.build(org.getId(), payment);

        RiskProfile profile = new RiskProfile(RiskProfile.DEFAULT_POINTS, org.getReviewThreshold(), org.getBlockThreshold());
        RiskResult result =  riskEngine.evaluate(payment, ctx, profile);

        PaymentRecord saved = payments.save(new PaymentRecord(org.getId(), payment, result));

        return new PaymentResponse(saved.getId(), result.decision(), result.score(), result.triggeredRules());

    }

    public PaymentView get(String apiKey, Long id) {
        ApiKey key = access.authenticate(apiKey);
        return payments.findByIdAndOrganizationId(id, key.getOrganizationId())
                .map(PaymentView::from)
                .orElseThrow(NotFoundException::new);
    }


    @Transactional
    public PaymentView review(String apiKey, Long id, ReviewRequest request) {
        ApiKey key = access.authenticate(apiKey);
        access.requireRole(key, Role.ADMIN);                                   // wrong role -> 403
        PaymentRecord record = payments.findByIdAndOrganizationId(id, key.getOrganizationId())
                .orElseThrow(NotFoundException::new);                          // other org's id -> 404
        if (record.getDecision() != Decision.REVIEW || request.decision() == Decision.REVIEW) {
            throw new IllegalArgumentException("only a REVIEW payment can be set to APPROVE or BLOCK");
        }
        record.review(request.decision());
        return PaymentView.from(record);
    }
}
