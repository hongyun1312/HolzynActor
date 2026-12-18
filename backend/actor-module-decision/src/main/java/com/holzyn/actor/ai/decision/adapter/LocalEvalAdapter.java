/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.ai.decision.adapter;

import com.holzyn.actor.ai.decision.protocol.DecisionProtocol;
import com.holzyn.actor.ai.decision.protocol.LocalEvalBatchProtocol;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Generic local batch-decision adapter (0.6B model, batch state protocol).
 * Public build: identifiers and the default endpoint are neutral placeholders, and
 * bundled local weight provisioning is disabled for this adapter.
 */
@Component
public class LocalEvalAdapter implements DecisionAdapter {

    /** Adapter ID; also used as the local deployment directory name and config value. */
    public static final String ID = "local-eval";

    private final DecisionProtocol protocol;

    /** Creates the adapter with the batch protocol injected by Spring. */
    @Autowired
    public LocalEvalAdapter(LocalEvalBatchProtocol protocol) {
        this.protocol = protocol;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "LocalEval 0.6B";
    }

    @Override
    public String vendor() {
        return "local";
    }

    @Override
    public String description() {
        return "0.6B 并行决策模型，批量状态一次前向出全部概率分布，零解码、延迟最低。";
    }

    @Override
    public DecisionProtocol protocol() {
        return protocol;
    }

    @Override
    public String defaultModelId() {
        return ID;
    }

    @Override
    public String defaultBaseUrl() {
        return "http://127.0.0.1:8765/v1";
    }

    @Override
    public String defaultEvaluatePath() {
        return LocalEvalBatchProtocol.DEFAULT_PATH;
    }

    @Override
    public boolean localDeployable() {
        return false;
    }

    @Override
    public String weightsRepo() {
        return "";
    }

    @Override
    public String weightsRevision() {
        return "";
    }

    @Override
    public String runtimeKind() {
        return "repo-script";
    }

    @Override
    public List<String> pipPackages() {
        return List.of("torch", "transformers", "safetensors", "fastapi", "uvicorn", "huggingface_hub");
    }

    @Override
    public List<String> weightFilePatterns() {
        return List.of("*.safetensors", "config.json", "tokenizer/*", "backbone_config/*");
    }

    @Override
    public long approxWeightsBytes() {
        // 0.6B bf16 weighs about 1.2 GB plus tokenizer and config files.
        return 1_300_000_000L;
    }

    @Override
    public int defaultLocalPort() {
        return 8765;
    }

    @Override
    public String licenseName() {
        return "Apache-2.0";
    }

    @Override
    public String docsUrl() {
        return "";
    }

    @Override
    public LocalEndpoint localEndpoint(int port) {
        return new LocalEndpoint("http://127.0.0.1:" + port, "/api/evaluate");
    }

    @Override
    public String sourceRepo() {
        return "";
    }

    @Override
    public List<String> serveCommand(String pythonExe, String repoDir, String weightsDir, int port) {
        return List.of(pythonExe, repoDir + "/scripts/serve_decisions.py",
                "--checkpoint-dir", weightsDir,
                "--port", String.valueOf(port),
                "--disable-native-triton");
    }
}
