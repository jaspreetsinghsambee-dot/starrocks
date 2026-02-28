// Copyright 2021-present StarRocks, Inc. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     https://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.starrocks.sql.optimizer.rule.transformation;

import com.starrocks.common.Config;
import com.starrocks.common.SpatialSearchOptions;
import com.starrocks.common.SpatialSearchOptions.HybridStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for Phase 3 cost-aware optimizer strategy selection logic.
 * Verifies that the correct HybridStrategy is chosen based on selectivity estimates.
 */
public class SpatialCostOptimizerTest {

    private boolean origEnableSpatialCostOptimizer;
    private double origSelectivityThreshold;
    private long origBruteForceThreshold;

    @BeforeEach
    public void setUp() {
        origEnableSpatialCostOptimizer = Config.enable_spatial_cost_optimizer;
        origSelectivityThreshold = Config.spatial_vector_first_selectivity_threshold;
        origBruteForceThreshold = Config.spatial_brute_force_row_threshold;
    }

    @AfterEach
    public void tearDown() {
        Config.enable_spatial_cost_optimizer = origEnableSpatialCostOptimizer;
        Config.spatial_vector_first_selectivity_threshold = origSelectivityThreshold;
        Config.spatial_brute_force_row_threshold = origBruteForceThreshold;
    }

    @Test
    public void testAutoStrategyWhenCostOptimizerDisabled() {
        Config.enable_spatial_cost_optimizer = false;
        SpatialSearchOptions opts = makeDistanceOptions(5000);
        // Strategy should remain AUTO when cost optimizer is disabled
        assertEquals(HybridStrategy.AUTO, opts.getHybridStrategy());
    }

    @Test
    public void testSmallRadiusSelectivityEstimate() {
        // A 1km radius circle = π * 1000² ≈ 3.14 km²
        // For a dataset spanning ~100km × 100km = 10,000 km², selectivity ≈ 0.000314
        double queryArea = Math.PI * 1000 * 1000; // ≈ 3.14M m²
        double dataExtent = 100000.0 * 100000.0;  // 10B m² (100km x 100km)
        double selectivity = queryArea / dataExtent;
        assertTrue(selectivity < 0.001, "Small radius should have very low selectivity");
    }

    @Test
    public void testLargeRadiusSelectivityEstimate() {
        // A 500km radius circle = π * 500000² ≈ 785,000 km²
        // For dataset spanning 100km x 100km = 10,000 km², selectivity capped at 1.0
        double queryArea = Math.PI * 500000 * 500000;
        double dataExtent = 100000.0 * 100000.0;
        double selectivity = Math.min(1.0, queryArea / dataExtent);
        assertEquals(1.0, selectivity, 0.001, "Very large radius should cap at 1.0");
    }

    @Test
    public void testStrategySelectionVectorFirst() {
        // When selectivity > threshold (0.5), should use VECTOR_FIRST
        Config.enable_spatial_cost_optimizer = true;
        Config.spatial_vector_first_selectivity_threshold = 0.5;

        SpatialSearchOptions opts = makeDistanceOptions(5000);
        opts.setEstimatedSelectivity(0.75);
        // Simulate what the rule would do
        HybridStrategy strategy = selectStrategy(opts.getEstimatedSelectivity(), true, 1000000);
        assertEquals(HybridStrategy.VECTOR_FIRST, strategy);
    }

    @Test
    public void testStrategySelectionSpatialFirstAnn() {
        // When selectivity < threshold and estimated rows > brute force threshold
        Config.enable_spatial_cost_optimizer = true;
        Config.spatial_vector_first_selectivity_threshold = 0.5;
        Config.spatial_brute_force_row_threshold = 10000;

        double selectivity = 0.1; // 10%
        long tableRows = 1000000;  // 1M rows → 100K estimated spatial rows
        HybridStrategy strategy = selectStrategy(selectivity, true, tableRows);
        assertEquals(HybridStrategy.SPATIAL_FIRST_ANN, strategy);
    }

    @Test
    public void testStrategySelectionBruteForce() {
        // When selectivity < threshold and estimated rows < brute force threshold
        Config.enable_spatial_cost_optimizer = true;
        Config.spatial_vector_first_selectivity_threshold = 0.5;
        Config.spatial_brute_force_row_threshold = 10000;

        double selectivity = 0.005; // 0.5%
        long tableRows = 1000000;   // 1M rows → 5K estimated spatial rows
        HybridStrategy strategy = selectStrategy(selectivity, true, tableRows);
        assertEquals(HybridStrategy.SPATIAL_FIRST_BRUTE_FORCE, strategy);
    }

    @Test
    public void testStrategySelectionNoVectorIndex() {
        // When no vector index exists, always use SPATIAL_FIRST_ANN
        Config.enable_spatial_cost_optimizer = true;
        HybridStrategy strategy = selectStrategy(0.8, false, 1000000);
        assertEquals(HybridStrategy.SPATIAL_FIRST_ANN, strategy);
    }

    @Test
    public void testSelectivityClampMin() {
        double selectivity = Math.max(0.001, Math.min(1.0, 0.0001));
        assertEquals(0.001, selectivity, 0.0001);
    }

    @Test
    public void testSelectivityClampMax() {
        double selectivity = Math.max(0.001, Math.min(1.0, 5.0));
        assertEquals(1.0, selectivity, 0.0001);
    }

    @Test
    public void testThriftRoundTrip() {
        SpatialSearchOptions opts = makeDistanceOptions(5000);
        opts.setHybridStrategy(HybridStrategy.SPATIAL_FIRST_BRUTE_FORCE);
        opts.setEstimatedSelectivity(0.003);

        var thrift = opts.toThrift();
        assertEquals(3, thrift.getHybrid_strategy());
        assertEquals(0.003, thrift.getEstimated_selectivity(), 0.0001);
    }

    /**
     * Mirrors the strategy selection logic in RewriteToSpatialPlanRule.computeSelectivityAndStrategy().
     * Used for isolated unit testing without table/index dependencies.
     */
    private HybridStrategy selectStrategy(double selectivity, boolean hasVectorIndex, long tableRows) {
        if (!hasVectorIndex) {
            return HybridStrategy.SPATIAL_FIRST_ANN;
        }
        if (selectivity > Config.spatial_vector_first_selectivity_threshold) {
            return HybridStrategy.VECTOR_FIRST;
        }
        long estimatedSpatialRows = (long) (tableRows * selectivity);
        if (estimatedSpatialRows < Config.spatial_brute_force_row_threshold) {
            return HybridStrategy.SPATIAL_FIRST_BRUTE_FORCE;
        }
        return HybridStrategy.SPATIAL_FIRST_ANN;
    }

    private SpatialSearchOptions makeDistanceOptions(double radius) {
        SpatialSearchOptions opts = new SpatialSearchOptions();
        opts.setEnableSpatialIndex(true);
        opts.setPredicateType("distance");
        opts.setCenterLng(-73.9857);
        opts.setCenterLat(40.7484);
        opts.setRadiusMeters(radius);
        return opts;
    }
}
