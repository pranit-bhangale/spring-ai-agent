package com.pranit.agent;

import com.pranit.agent.formatter.ConsoleFormatter;
import com.pranit.agent.model.Decision;
import com.pranit.agent.model.Review;
import com.pranit.agent.model.Talk;
import com.pranit.agent.model.Verdict;
import com.pranit.agent.service.Talks;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.NestedExceptionUtils;

import java.util.List;
import java.util.Scanner;

@Slf4j(topic = "committee")
@SpringBootApplication
public class AgentApplication {

    private static final String AGENT_ID = "agent-01";
    private static final Scanner INPUT = new Scanner(System.in);

    static void main(String[] args) {
        SpringApplication.run(AgentApplication.class, args);
    }

    private static void print(String reviewer, Review review) {
        log.info("{}", ConsoleFormatter.bold("  " + reviewer));
        log.info("{}{}", ConsoleFormatter.success("    + "), review.strength());
        log.info("{}{}", ConsoleFormatter.error("    - "), review.concern());
        log.info("");
    }

    private static void printHeader() {
        log.info("");
        log.info("{}", ConsoleFormatter.title("🎤 TALK REVIEW COMMITTEE"));
        log.info("{}", ConsoleFormatter.divider());
    }

    private static void printTalk(Talk talk) {
        log.info("{}", ConsoleFormatter.bold("Talk Details"));
        log.info("{}{}", ConsoleFormatter.info("Title: "), talk.title());
        log.info("{}{}", ConsoleFormatter.info("Track: "), talk.track());
        log.info("{}", ConsoleFormatter.divider());
    }

    private static void printDecision(Decision decision) {
        log.info("{}", ConsoleFormatter.title("📋 REVIEW PANEL"));
        print("Track Fit", decision.panel().trackFit());
        print("Audience", decision.panel().audience());
        print("Title", decision.panel().title());
        double average = decision.panel().averageScore();
        log.info("{}", ConsoleFormatter.divider());
        String averageColor = average >= 4
                ? ConsoleFormatter.success("Average: ") : average >= 3
                ? ConsoleFormatter.warning("Average: ") : ConsoleFormatter.error("Average: ");
        log.info("{}{}", averageColor, ConsoleFormatter.bold("%.1f/5".formatted(average)));
        log.info("{}", ConsoleFormatter.divider());
    }

    private static void printPaused(int index, String runId) {
        String runFlag = runId.equals(defaultRunId(index)) ? "" : " --run=" + runId;
        log.info("");
        log.warn("{}", ConsoleFormatter.warning("⏸ REVIEW PAUSED"));
        log.info("{}", ConsoleFormatter.divider());
        log.info("{}", ConsoleFormatter.muted("This is a close call. The organizer must decide."));
        log.info("");
        log.info("{}", ConsoleFormatter.bold("To decide later, run again with:"));
        log.info("{}", ConsoleFormatter.success("  --talk=" + index + runFlag + " --accept"));
        log.info("{}", ConsoleFormatter.error("  --talk=" + index + runFlag + " --reject"));
        log.info("{}", ConsoleFormatter.divider());
    }

    private static void option(String coloredKey, String label) {
        log.info("  {}  {}", coloredKey, label);
    }

    private static String readLine(String prompt) {
        System.out.print(prompt);
        return INPUT.hasNextLine() ? INPUT.nextLine().trim().toLowerCase() : null;
    }

    private static Verdict askOrganizer() {
        log.info("");
        log.warn("{}", ConsoleFormatter.warning("⏸ CLOSE CALL - the organizer must decide"));
        log.info("{}", ConsoleFormatter.divider());
        option(ConsoleFormatter.success("[a]"), "Accept the talk");
        option(ConsoleFormatter.error("[r]"), "Reject the talk");
        option(ConsoleFormatter.muted("[l]"), "Decide later");
        log.info("");

        while (true) {
            String answer = readLine("Organizer decision: ");
            if (answer == null || answer.equals("l")) return null;
            if (answer.equals("a")) return Verdict.ACCEPTED;
            if (answer.equals("r")) return Verdict.REJECTED;
        }
    }

    private static Choice askChoice(Outcome outcome) {
        boolean failed = outcome == Outcome.FAILED;

        log.info("");
        log.info("{}", ConsoleFormatter.divider());
        log.info("{}", ConsoleFormatter.bold("What would you like to do?"));
        option(ConsoleFormatter.info("[r]"), failed ? "Rerun (try again)" : "Rerun this talk");
        if (!failed) {
            option(ConsoleFormatter.info("[t]"), "Review another talk");
        }
        option(ConsoleFormatter.error("[q]"), "Quit");
        log.info("");

        while (true) {
            String answer = readLine("Choose: ");
            if (answer == null || answer.equals("q")) return Choice.QUIT;
            if (answer.equals("r")) return Choice.RERUN;
            if (!failed && answer.equals("t")) return Choice.OTHER_TALK;
        }
    }

    private static String defaultRunId(int index) {
        return "talk-" + index;
    }

    private static void printFailure(Exception e) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
        log.error("{}", ConsoleFormatter.error("✗ Review failed: " + cause.getMessage()));
    }

    private static Outcome resume(Agent<Talk, Verdict> committee, RunIdentification run, Verdict answer) {
        log.info("{}", ConsoleFormatter.title("👤 ORGANIZER DECISION"));
        log.info("{}", answer == Verdict.ACCEPTED
                ? ConsoleFormatter.success("✓ ACCEPTED") : ConsoleFormatter.error("✗ REJECTED"));
        log.info("{}", ConsoleFormatter.divider());
        try {
            String result = String.valueOf(committee.resumeResult(run, answer).output());
            log.info("{}{}", ConsoleFormatter.info("Final result: "), result);
            return Outcome.SUCCESS;
        } catch (Exception e) {
            printFailure(e);
            return Outcome.FAILED;
        }
    }

    private static Outcome review(Agent<Talk, Verdict> committee, Talk talk, int index, String runId) {
        RunIdentification run = new RunIdentification(AGENT_ID, runId);
        try {
            log.info("{}", ConsoleFormatter.title("🤖 COMMITTEE REVIEW"));
            String result = String.valueOf(committee.result(talk, run).output());
            log.info("{}{}", ConsoleFormatter.info("Chair: "), result);
            log.info("");
            log.info("{}", ConsoleFormatter.success("✓ Review completed"));
            return Outcome.SUCCESS;
        } catch (InteractionRequiredException closeCall) {
            printDecision((Decision) closeCall.getPayload());
            Verdict answer = askOrganizer();
            if (answer == null) {
                printPaused(index, runId);
                return Outcome.SUCCESS;
            }
            return resume(committee, run, answer);
        } catch (Exception e) {
            printFailure(e);
            return Outcome.FAILED;
        }
    }

    private static int optionInt(ApplicationArguments args) {
        List<String> values = args.getOptionValues("talk");
        return (values == null || values.isEmpty()) ? 0 : Integer.parseInt(values.getFirst());
    }

    private static String optionString(ApplicationArguments args, String fallback) {
        List<String> values = args.getOptionValues("run");
        return (values == null || values.isEmpty()) ? fallback : values.getFirst();
    }

    @Bean
    ApplicationRunner reviewOneTalk(Talks talks, Agent<Talk, Verdict> committee) {
        return args -> {
            int index = optionInt(args);
            String runId = optionString(args, defaultRunId(index));
            int attempt = 0;
            Verdict resumeAnswer = null;
            Talk talk = talks.get(index);
            printHeader();
            printTalk(talk);
            Outcome outcome;
            if (args.containsOption("accept") || args.containsOption("reject")) {
                resumeAnswer = args.containsOption("accept") ? Verdict.ACCEPTED : Verdict.REJECTED;
                outcome = resume(committee, new RunIdentification(AGENT_ID, runId), resumeAnswer);
            } else {
                outcome = review(committee, talk, index, runId);
            }
            while (true) {
                Choice choice = askChoice(outcome);
                if (choice == Choice.QUIT) {
                    log.info("{}", ConsoleFormatter.muted("Goodbye."));
                    return;
                }
                if (choice == Choice.OTHER_TALK) {
                    String value = readLine("Talk number: ");
                    if (value == null) return;
                    try {
                        int newIndex = Integer.parseInt(value);
                        talk = talks.get(newIndex);
                        index = newIndex;
                    } catch (Exception e) {
                        log.error("{}", ConsoleFormatter.error("✗ Invalid talk number: " + value));
                        continue;
                    }
                    attempt = 0;
                    runId = defaultRunId(index);
                    resumeAnswer = null;
                } else if (outcome == Outcome.SUCCESS) {
                    attempt++;
                    runId = defaultRunId(index) + "-" + attempt;
                    resumeAnswer = null;
                }
                printHeader();
                printTalk(talk);
                outcome = resumeAnswer != null
                        ? resume(committee, new RunIdentification(AGENT_ID, runId), resumeAnswer)
                        : review(committee, talk, index, runId);
            }
        };
    }

    private enum Outcome {SUCCESS, FAILED}

    private enum Choice {RERUN, OTHER_TALK, QUIT}
}