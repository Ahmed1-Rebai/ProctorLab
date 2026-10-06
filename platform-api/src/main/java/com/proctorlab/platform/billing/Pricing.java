package com.proctorlab.platform.billing;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.billing.BillingApi.ExamEstimate;
import com.proctorlab.platform.billing.BillingApi.Quote;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/** What an exam or a session costs, from what it is: its coding environment, its time allowed, its candidates. */
@Service
@Transactional(readOnly = true)
public class Pricing {

	private final JdbcClient jdbc;

	private final PriceList prices;

	Pricing(JdbcClient jdbc, PriceList prices) {
		this.jdbc = jdbc;
		this.prices = prices;
	}

	/** One of the signed-in organization's exams, for this many candidates, as a session scheduled now would cost. */
	public ExamEstimate estimateExam(UUID examId, int candidates) {
		String institution = CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
		record Exam(int duration, String security, @Nullable String template) {
		}
		Exam exam = jdbc.sql("""
				select e.duration_minutes, e.security_level,
				       (select env.template from exam_items i join environments env on env.id = (i.content->>'environmentId')::uuid
				        where i.exam_id = e.id and i.content->>'type' = 'CODING' order by i.position limit 1) as template
				from exams e where e.id = :exam and e.institution_id = :institution
				""")
			.param("exam", examId).param("institution", institution)
			.query((rs, n) -> new Exam(rs.getInt("duration_minutes"), rs.getString("security_level"), rs.getString("template")))
			.optional()
			.orElseThrow(() -> new NotFoundException("Exam not found", "No exam " + examId + " in your organization."));
		String plan = plan(institution);
		boolean first = "PAY_PER_SESSION".equals(plan) && !hasSessions(institution);
		Quote quote = prices.quote(exam.template() == null ? PriceList.NONE : exam.template(), exam.duration(), candidates,
				"SECURE_CLIENT".equals(exam.security()), first ? prices.freeCandidates() : 0);
		return new ExamEstimate(quote, plan, first);
	}

	String plan(String institution) {
		return jdbc.sql("select plan from institutions where id = :id").param("id", institution).query(String.class).optional().orElse("CONTRACT");
	}

	private boolean hasSessions(String institution) {
		return jdbc.sql("select exists (select 1 from exam_sessions where institution_id = :id)").param("id", institution)
			.query(Boolean.class).single();
	}

}
