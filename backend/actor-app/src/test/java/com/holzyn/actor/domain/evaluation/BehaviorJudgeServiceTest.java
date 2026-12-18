package com.holzyn.actor.domain.evaluation;

import com.holzyn.actor.domain.evaluation.entity.ActorEvalRun;
import com.holzyn.actor.domain.evaluation.entity.ActorEvalSample;
import com.holzyn.actor.domain.evaluation.entity.ActorEvalScore;
import com.holzyn.actor.domain.evaluation.repository.ActorEvalRunRepository;
import com.holzyn.actor.domain.evaluation.repository.ActorEvalSampleRepository;
import com.holzyn.actor.domain.evaluation.repository.ActorEvalScoreRepository;
import com.holzyn.actor.ai.judge.JudgeScoreParse;
import com.holzyn.actor.shared.dto.platform.JudgeScore;
import com.holzyn.actor.shared.port.platform.JudgePort;
import com.holzyn.actor.shared.port.PromptCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.evaluation.service.BehaviorJudgeService;

/**
 * Unit tests of BehaviorJudgeService, the O2.5 P2-1 orchestrator of an evaluation batch run: sample, score, persist
 * and summarise into a report.
 */
class BehaviorJudgeServiceTest {

    private ActorEvalRunRepository evalRunRepository;
    private ActorEvalSampleRepository sampleRepository;
    private ActorEvalScoreRepository scoreRepository;
    private DecisionSampleSampler sampler;
    private JudgePort judgePort;
    private PromptCatalog promptTemplateService;
    private EvaluationProperties properties;
    private BehaviorJudgeService service;

    /** Constant judge output, a fixed JSON payload for the success path. */
    private static final String JUDGE_OK = "{\"scores\":{\"consistency\":5,\"reasonability\":4,\"context_usage\":4,"
            + "\"foresight\":3,\"naturalness\":5},"
            + "\"reasons\":{\"consistency\":\"符合性格\"},\"summary\":\"很好\"}";

    /**
     * A deterministic judge double, used instead of a Mockito mock because the mock occasionally lost its stub on a
     * concurrent call and returned null, which sent the concurrent scoring of a batch run into the catch block with a
     * NullPointerException and undercounted scoredCount by one, making the test flaky; the fake is concurrency-safe and
     * never flaky.
     *
 * changed the contract from JudgeScorer, which returned raw text for the caller to parse, to JudgePort, which
     * returns the parsed result from a single call. The double therefore returns a JudgeScore as the contract says, and
     * parsing runs through the real JudgeScoreParse, whose implementation moved to infra-ai with the judge client, so the
     * parsing rules covered here are still the same code as production.
     */
    private static class FakeJudgePort implements JudgePort {
        private final String model;
        private final String result;
        private final RuntimeException failure;

        FakeJudgePort(String model, String result, RuntimeException failure) {
            this.model = model;
            this.result = result;
            this.failure = failure;
        }

        @Override
        public JudgeScore score(String systemPrompt, String userPrompt) {
            if (failure != null) {
                throw failure;
            }
            JudgeScoreParse.JudgeResult parsed = JudgeScoreParse.parse(result);
            return new JudgeScore(parsed.scores(), parsed.reasons(), parsed.summary(), parsed.raw());
        }

        @Override
        public String modelName() {
            return model;
        }
    }

    @BeforeEach
    void setUp() {
        evalRunRepository = Mockito.mock(ActorEvalRunRepository.class);
        sampleRepository = Mockito.mock(ActorEvalSampleRepository.class);
        scoreRepository = Mockito.mock(ActorEvalScoreRepository.class);
        sampler = Mockito.mock(DecisionSampleSampler.class);
        judgePort = new FakeJudgePort("judge-model", JUDGE_OK, null);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        properties = new EvaluationProperties();
        ReflectionTestUtils.setField(properties, "defaultSampleCount", 20);
        ReflectionTestUtils.setField(properties, "judgeConcurrency", 4);
        ReflectionTestUtils.setField(properties, "judgeMaxInputChars", 4000);
        ReflectionTestUtils.setField(properties, "judgeProviderLabel", "ark-coding-v3");
        ReflectionTestUtils.setField(properties, "rubricVersion", "v1");
        service = new BehaviorJudgeService(evalRunRepository, sampleRepository, scoreRepository,
                sampler, judgePort, promptTemplateService, properties);
    }

    /** A full batch run: two samples scored successfully give a done run with scoredCount=2 and a summary holding the five-dimension statistics and the low-scoring samples. */
    @Test
    void runBatchScoresAndAggregates() throws Exception {
        ActorEvalRun run = run(1L);
        when(evalRunRepository.findById(1L)).thenReturn(Optional.of(run));
        when(evalRunRepository.save(any(ActorEvalRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sampleRepository.save(any(ActorEvalSample.class))).thenAnswer(inv -> {
            ActorEvalSample s = inv.getArgument(0);
            if (s.getId() == null) s.setId(s.getSeq().longValue());
            return s;
        });
        // The score collection and the batch summary read the same in-memory list, standing for the database rows, and
        // the judge pool writes scores into it concurrently, so it must be thread-safe: a bare ArrayList racing on add
        // can lose elements or throw during the resize and undercount scoredCount
        List<ActorEvalScore> savedScores = new java.util.concurrent.CopyOnWriteArrayList<>();
        when(scoreRepository.save(any(ActorEvalScore.class))).thenAnswer(inv -> {
            ActorEvalScore s = inv.getArgument(0);
            savedScores.add(s);
            return s;
        });
        when(scoreRepository.findByEvalRunIdOrderByIdAsc(1L)).thenAnswer(inv -> savedScores);
        when(sampler.sampleFromDb(anyLong(), any(), any(), any()))
                .thenReturn(List.of(sample("special:5", "沈砚秋", "action_gen", "刺激1", "决策1"),
                        sample("crowd:9", "王二", "dialog", "刺激2", "决策2")));
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), any(), any())).thenReturn("sys");
        when(promptTemplateService.render(anyLong(), anyLong(), any(), any())).thenReturn("user");

        service.runBatch(1L, new BehaviorJudgeService.EvalRunRequest("db", 5, 1440, null, null));

        assertEquals("done", run.getStatus());
        assertEquals(2, run.getScoredCount());
        assertEquals(2, run.getSampleCount());
        // Two scores persisted
        ArgumentCaptor<ActorEvalScore> captor = ArgumentCaptor.forClass(ActorEvalScore.class);
        verify(scoreRepository, Mockito.times(2)).save(captor.capture());
        assertEquals(42, captor.getAllValues().get(0).getTotalScore(), "(5+4+4+3+5)/5=4.2→42");
        // The summary JSON carries the five-dimension statistics
        JsonNode summary = new ObjectMapper().readTree(run.getSummaryJson());
        assertEquals(2, summary.get("sampleCount").asInt());
        assertEquals(42.0, summary.get("totalAvg").asDouble(), 0.01);
        assertTrue(summary.has("dimensions"));
        assertTrue(summary.get("dimensions").has("consistency"));
        assertTrue(summary.get("dimensions").has("naturalness"));
    }

    /** A failing sample: the batch run continues, the score row records the error and scoredCount stays 0. */
    @Test
    void runBatchToleratesJudgeFailure() throws Exception {
        // Switch to a throwing fake, standing for a judge timeout
        service = new BehaviorJudgeService(evalRunRepository, sampleRepository, scoreRepository,
                sampler, new FakeJudgePort("judge-model", null, new RuntimeException("judge 超时")),
                promptTemplateService, properties);
        ActorEvalRun run = run(1L);
        when(evalRunRepository.findById(1L)).thenReturn(Optional.of(run));
        when(evalRunRepository.save(any(ActorEvalRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sampleRepository.save(any(ActorEvalSample.class))).thenAnswer(inv -> {
            ActorEvalSample s = inv.getArgument(0);
            if (s.getId() == null) s.setId(s.getSeq().longValue());
            return s;
        });
        when(scoreRepository.findByEvalRunIdOrderByIdAsc(1L)).thenReturn(List.of());
        when(sampler.sampleFromDb(anyLong(), any(), any(), any()))
                .thenReturn(List.of(sample("special:5", "沈砚秋", "action_gen", "刺激", "决策")));
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), any(), any())).thenReturn("sys");
        when(promptTemplateService.render(anyLong(), anyLong(), any(), any())).thenReturn("user");

        service.runBatch(1L, new BehaviorJudgeService.EvalRunRequest("db", 5, 1440, null, null));

        assertEquals("done", run.getStatus());
        assertEquals(0, run.getScoredCount());
        ArgumentCaptor<ActorEvalScore> captor = ArgumentCaptor.forClass(ActorEvalScore.class);
        verify(scoreRepository).save(captor.capture());
        assertTrue(captor.getValue().getJudgeRawJson().contains("评分失败"));
    }

    /** An empty batch finishes straight away as done and the summary reports that no sample was available. */
    @Test
    void runBatchWithNoSamplesFinishesDone() throws Exception {
        ActorEvalRun run = run(1L);
        when(evalRunRepository.findById(1L)).thenReturn(Optional.of(run));
        when(evalRunRepository.save(any(ActorEvalRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sampler.sampleFromDb(anyLong(), any(), any(), any())).thenReturn(List.of());
        service.runBatch(1L, new BehaviorJudgeService.EvalRunRequest("db", 20, 1440, null, null));
        assertEquals("done", run.getStatus());
        assertEquals(0, run.getSampleCount());
        assertTrue(run.getSummaryJson().contains("无可用决策样本"));
    }

    /** startBatch answers 400 for a jsonl source without a path, and for a db source creates a pending batch that runs asynchronously. */
    @Test
    void startBatchValidatesAndCreates() {
        when(evalRunRepository.save(any(ActorEvalRun.class))).thenAnswer(inv -> {
            ActorEvalRun r = inv.getArgument(0);
            r.setId(7L);
            return r;
        });
        try {
            service.startBatch(1L, new BehaviorJudgeService.EvalRunRequest("jsonl", 5, 1440, null, null));
        } catch (com.holzyn.actor.shared.error.BizException e) {
            assertEquals(400, e.getCode());
        }
        ActorEvalRun r = service.startBatch(1L, new BehaviorJudgeService.EvalRunRequest("db", 5, 1440, null, null));
        assertEquals("pending", r.getStatus());
        assertEquals("ark-coding-v3", r.getJudgeProvider());
        assertEquals("judge-model", r.getJudgeModel());
    }

    private ActorEvalRun run(Long id) {
        ActorEvalRun r = new ActorEvalRun();
        r.setId(id);
        r.setProjectId(1L);
        r.setSampleSource("db");
        r.setStatus("pending");
        return r;
    }

    private DecisionSample sample(String ref, String name, String scene, String stimulus, String response) {
        return new DecisionSample("db", ref, name, scene, "success", null, stimulus, "ctx", response, "t");
    }
}
