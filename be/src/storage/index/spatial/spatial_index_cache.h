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

#pragma once

#include <memory>
#include <shared_mutex>
#include <string>
#include <unordered_map>

#include "base/statusor.h"
#include "storage/index/spatial/spatial_index_reader.h"

namespace starrocks {

// Global cache for spatial index files, keyed by file path.
// Uses shared_mutex to allow concurrent reads with exclusive writes.
class SpatialIndexCache {
public:
    static SpatialIndexCache* instance() {
        static SpatialIndexCache s_instance;
        return &s_instance;
    }

    // Get a cached reader or load from disk if not cached.
    // Returns a shared_ptr so the reader stays alive while in use.
    StatusOr<std::shared_ptr<SpatialIndexReader>> get_or_load(const std::string& file_path);

    // Remove a cached entry (e.g., on tablet drop).
    void erase(const std::string& file_path);

    // Clear all cached entries.
    void clear();

    size_t size() const;

private:
    SpatialIndexCache() = default;

    mutable std::shared_mutex _mutex;
    std::unordered_map<std::string, std::shared_ptr<SpatialIndexReader>> _cache;
};

} // namespace starrocks
