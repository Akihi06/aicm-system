package com.aicm.shared.retention;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "aicm.retention.enabled", havingValue = "true")
public class RetentionJob {
    private final JdbcTemplate jdbc;
    public RetentionJob(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Scheduled(fixedDelayString = "${aicm.retention.interval-ms:3600000}")
    @Transactional
    public void redact() {
        jdbc.update("DELETE FROM departure_targets WHERE ended_at <= CURRENT_TIMESTAMP(3) - INTERVAL 7 DAY");
        // Keep the user's editable draft and any confirmed tasks. Expire the input and quoted excerpts.
        jdbc.update("""
            UPDATE ai_inputs i LEFT JOIN ai_drafts d ON d.input_id=i.input_id
                LEFT JOIN ai_suggestions s ON s.input_id=i.input_id
            SET i.original_text=NULL, i.original_image=NULL, i.image_media_type=NULL,
                d.evidence_json=JSON_OBJECT(), s.evidence_json=JSON_OBJECT()
            WHERE i.expires_at<=CURRENT_TIMESTAMP(3) AND (i.original_text IS NOT NULL OR i.original_image IS NOT NULL)
            """);
        // Use the later decision. Never redact an open appeal or a report still awaiting review.
        jdbc.update("""
            UPDATE governance_reports r
            LEFT JOIN moderation_actions a ON a.report_id=r.report_id
            LEFT JOIN governance_appeals p ON p.action_id=a.action_id
            SET r.description_text='材料已到期',r.priority_reason='材料已到期',r.review_reason='材料已到期',
                r.evidence_snapshot_json=JSON_OBJECT(),r.evidence_attachment=NULL,r.evidence_media_type=NULL,
                a.pre_state_json=JSON_OBJECT(),a.result_text='材料已到期',
                p.reason_text='材料已到期',p.review_reason='材料已到期',p.attachment=NULL,p.attachment_media_type=NULL,
                p.recovery_result=NULL,r.redacted_at=CURRENT_TIMESTAMP(3)
            WHERE r.redacted_at IS NULL AND r.report_status<>'PENDING'
              AND r.reviewed_at<CURRENT_TIMESTAMP(3)-INTERVAL 180 DAY
              AND (p.appeal_id IS NULL OR (p.appeal_status<>'PENDING' AND p.reviewed_at<CURRENT_TIMESTAMP(3)-INTERVAL 180 DAY))
            """);
        jdbc.update("""
            UPDATE governance_audit_log l
            LEFT JOIN governance_appeals p ON l.target_type='APPEAL' AND l.target_id=p.appeal_id
            LEFT JOIN moderation_actions a ON (a.action_id=p.action_id OR (l.target_type='ACTION' AND a.action_id=l.target_id))
            JOIN governance_reports r ON r.report_id=IF(l.target_type='REPORT',l.target_id,a.report_id)
            SET l.reason_text='材料已到期',l.result_json=JSON_OBJECT()
            WHERE r.redacted_at IS NOT NULL AND l.reason_text<>'材料已到期'
            """);
    }
}
