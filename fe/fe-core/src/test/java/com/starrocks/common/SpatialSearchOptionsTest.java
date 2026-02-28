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

package com.starrocks.common;

import com.starrocks.thrift.TSpatialSearchOptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SpatialSearchOptionsTest {

    @Test
    public void testHybridStrategyEnum() {
        assertEquals(0, SpatialSearchOptions.HybridStrategy.AUTO.getValue());
        assertEquals(1, SpatialSearchOptions.HybridStrategy.VECTOR_FIRST.getValue());
        assertEquals(2, SpatialSearchOptions.HybridStrategy.SPATIAL_FIRST_ANN.getValue());
        assertEquals(3, SpatialSearchOptions.HybridStrategy.SPATIAL_FIRST_BRUTE_FORCE.getValue());
    }

    @Test
    public void testDefaultValues() {
        SpatialSearchOptions opts = new SpatialSearchOptions();
        assertEquals(SpatialSearchOptions.HybridStrategy.AUTO, opts.getHybridStrategy());
        assertEquals(1.0, opts.getEstimatedSelectivity(), 0.001);
    }

    @Test
    public void testToThriftIncludesStrategyFields() {
        SpatialSearchOptions opts = new SpatialSearchOptions();
        opts.setEnableSpatialIndex(true);
        opts.setPredicateType("distance");
        opts.setCenterLng(-73.9857);
        opts.setCenterLat(40.7484);
        opts.setRadiusMeters(5000);
        opts.setHybridStrategy(SpatialSearchOptions.HybridStrategy.SPATIAL_FIRST_ANN);
        opts.setEstimatedSelectivity(0.05);

        TSpatialSearchOptions thrift = opts.toThrift();
        assertNotNull(thrift);
        assertTrue(thrift.isSetHybrid_strategy());
        assertEquals(2, thrift.getHybrid_strategy());
        assertTrue(thrift.isSetEstimated_selectivity());
        assertEquals(0.05, thrift.getEstimated_selectivity(), 0.001);
    }

    @Test
    public void testToThriftAutoStrategy() {
        SpatialSearchOptions opts = new SpatialSearchOptions();
        opts.setEnableSpatialIndex(true);
        opts.setPredicateType("distance");
        // Default strategy is AUTO (0)

        TSpatialSearchOptions thrift = opts.toThrift();
        assertEquals(0, thrift.getHybrid_strategy());
    }

    @Test
    public void testExplainStringShowsStrategyWhenNotAuto() {
        SpatialSearchOptions opts = new SpatialSearchOptions();
        opts.setEnableSpatialIndex(true);
        opts.setPredicateType("distance");
        opts.setCenterLng(-73.9857);
        opts.setCenterLat(40.7484);
        opts.setRadiusMeters(5000);
        opts.setHybridStrategy(SpatialSearchOptions.HybridStrategy.SPATIAL_FIRST_BRUTE_FORCE);
        opts.setEstimatedSelectivity(0.002);

        String explain = opts.getExplainString("  ");
        assertTrue(explain.contains("Strategy: SPATIAL_FIRST_BRUTE_FORCE"));
        assertTrue(explain.contains("Selectivity: 0.0020"));
    }

    @Test
    public void testExplainStringHidesStrategyWhenAuto() {
        SpatialSearchOptions opts = new SpatialSearchOptions();
        opts.setEnableSpatialIndex(true);
        opts.setPredicateType("distance");
        opts.setCenterLng(0);
        opts.setCenterLat(0);
        opts.setRadiusMeters(1000);
        // Default is AUTO

        String explain = opts.getExplainString("  ");
        assertTrue(!explain.contains("Strategy:"));
    }

    @Test
    public void testVectorFirstStrategy() {
        SpatialSearchOptions opts = new SpatialSearchOptions();
        opts.setHybridStrategy(SpatialSearchOptions.HybridStrategy.VECTOR_FIRST);
        opts.setEstimatedSelectivity(0.75);

        TSpatialSearchOptions thrift = opts.toThrift();
        assertEquals(1, thrift.getHybrid_strategy());
        assertEquals(0.75, thrift.getEstimated_selectivity(), 0.001);
    }
}
