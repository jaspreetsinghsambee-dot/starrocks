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

#include "storage/index/spatial/spatial_index_cache.h"

#include "common/status.h"

namespace starrocks {

StatusOr<std::shared_ptr<SpatialIndexReader>> SpatialIndexCache::get_or_load(const std::string& file_path) {
    // Fast path: shared lock for concurrent reads
    {
        std::shared_lock<std::shared_mutex> rlock(_mutex);
        auto it = _cache.find(file_path);
        if (it != _cache.end()) {
            return it->second;
        }
    }

    // Slow path: load from disk, then insert under exclusive lock
    auto reader = std::make_shared<SpatialIndexReader>();
    RETURN_IF_ERROR(reader->load(file_path));

    std::unique_lock<std::shared_mutex> wlock(_mutex);
    // Double-check: another thread may have loaded it while we were reading from disk
    auto [it, inserted] = _cache.emplace(file_path, std::move(reader));
    return it->second;
}

void SpatialIndexCache::erase(const std::string& file_path) {
    std::unique_lock<std::shared_mutex> wlock(_mutex);
    _cache.erase(file_path);
}

void SpatialIndexCache::clear() {
    std::unique_lock<std::shared_mutex> wlock(_mutex);
    _cache.clear();
}

size_t SpatialIndexCache::size() const {
    std::shared_lock<std::shared_mutex> rlock(_mutex);
    return _cache.size();
}

} // namespace starrocks
