import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CacheMemorySimulator {

    public static void main(String[] args) {
        new ConsoleApp().run();
    }

    enum Unit {
        BYTES("Bytes", 1L),
        KB("KB", 1024L),
        MB("MB", 1024L * 1024L);

        private final String label;
        private final long multiplier;

        Unit(String label, long multiplier) {
            this.label = label;
            this.multiplier = multiplier;
        }

        long toBytes(long value) {
            return value * multiplier;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    enum MappingType {
        DIRECT_MAPPED("Direct Mapped"),
        SET_ASSOCIATIVE("Set Associative"),
        FULLY_ASSOCIATIVE("Fully Associative");

        private final String label;

        MappingType(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    enum ReplacementPolicy {
        LRU("LRU"),
        FIFO("FIFO");

        private final String label;

        ReplacementPolicy(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    static final class CacheConfiguration {
        final long cacheSizeBytes;
        final long mainMemorySizeBytes;
        final long blockSizeBytes;
        final MappingType selectedMappingType;
        final MappingType effectiveMappingType;
        final boolean autoDetectedFullyAssociative;
        final int cacheLineCount;
        final long mainMemoryBlockCount;
        final int associativity;
        final int setCount;
        final ReplacementPolicy replacementPolicy;
        final int physicalAddressBits;
        final int wordOffsetBits;
        final int indexBits;
        final int tagBits;

        private CacheConfiguration(long cacheSizeBytes,
                                   long mainMemorySizeBytes,
                                   long blockSizeBytes,
                                   MappingType selectedMappingType,
                                   MappingType effectiveMappingType,
                                   boolean autoDetectedFullyAssociative,
                                   int cacheLineCount,
                                   long mainMemoryBlockCount,
                                   int associativity,
                                   int setCount,
                                   ReplacementPolicy replacementPolicy,
                                   int physicalAddressBits,
                                   int wordOffsetBits,
                                   int indexBits,
                                   int tagBits) {
            this.cacheSizeBytes = cacheSizeBytes;
            this.mainMemorySizeBytes = mainMemorySizeBytes;
            this.blockSizeBytes = blockSizeBytes;
            this.selectedMappingType = selectedMappingType;
            this.effectiveMappingType = effectiveMappingType;
            this.autoDetectedFullyAssociative = autoDetectedFullyAssociative;
            this.cacheLineCount = cacheLineCount;
            this.mainMemoryBlockCount = mainMemoryBlockCount;
            this.associativity = associativity;
            this.setCount = setCount;
            this.replacementPolicy = replacementPolicy;
            this.physicalAddressBits = physicalAddressBits;
            this.wordOffsetBits = wordOffsetBits;
            this.indexBits = indexBits;
            this.tagBits = tagBits;
        }

        static CacheConfiguration create(long cacheValue,
                                         Unit cacheUnit,
                                         long mainMemoryValue,
                                         Unit memoryUnit,
                                         long blockValue,
                                         Unit blockUnit,
                                         MappingType mappingType,
                                         Integer associativityInput,
                                         ReplacementPolicy replacementPolicy) {
            long cacheSizeBytes = toBytes(cacheValue, cacheUnit, "Cache size");
            long mainMemorySizeBytes = toBytes(mainMemoryValue, memoryUnit, "Main memory size");
            long blockSizeBytes = toBytes(blockValue, blockUnit, "Block size");

            if (blockSizeBytes > cacheSizeBytes) {
                throw new IllegalArgumentException("Block size cannot be larger than cache size.");
            }
            if (blockSizeBytes > mainMemorySizeBytes) {
                throw new IllegalArgumentException("Block size cannot be larger than main memory size.");
            }
            if (cacheSizeBytes % blockSizeBytes != 0) {
                throw new IllegalArgumentException("Cache size must be an exact multiple of block size.");
            }
            if (mainMemorySizeBytes % blockSizeBytes != 0) {
                throw new IllegalArgumentException("Main memory size must be an exact multiple of block size.");
            }

            requirePowerOfTwo(mainMemorySizeBytes, "Main memory size in bytes");
            requirePowerOfTwo(blockSizeBytes, "Block size in bytes");

            long cacheLineCountLong = cacheSizeBytes / blockSizeBytes;
            long mainMemoryBlockCount = mainMemorySizeBytes / blockSizeBytes;

            if (cacheLineCountLong <= 0 || cacheLineCountLong > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Cache line count is too large for this simulator.");
            }

            int cacheLineCount = (int) cacheLineCountLong;
            int associativity;
            int setCount;
            boolean autoDetectedFullyAssociative = false;
            MappingType effectiveMappingType = mappingType;
            ReplacementPolicy effectiveReplacementPolicy = null;

            if (mappingType == MappingType.DIRECT_MAPPED) {
                requirePowerOfTwo(cacheLineCount, "Number of cache lines");
                associativity = 1;
                setCount = cacheLineCount;
            } else if (mappingType == MappingType.FULLY_ASSOCIATIVE) {
                associativity = cacheLineCount;
                setCount = 1;
                effectiveReplacementPolicy = requireReplacementPolicy(replacementPolicy);
            } else {
                if (associativityInput == null || associativityInput <= 0) {
                    throw new IllegalArgumentException("Associativity must be greater than zero.");
                }
                if (associativityInput > cacheLineCount) {
                    throw new IllegalArgumentException("Associativity cannot exceed the number of cache lines.");
                }
                if (cacheLineCount % associativityInput != 0) {
                    throw new IllegalArgumentException("Cache line count must be divisible by associativity.");
                }

                associativity = associativityInput;
                if (associativity == cacheLineCount) {
                    effectiveMappingType = MappingType.FULLY_ASSOCIATIVE;
                    autoDetectedFullyAssociative = true;
                    setCount = 1;
                } else {
                    setCount = cacheLineCount / associativity;
                    requirePowerOfTwo(setCount, "Number of sets");
                }
                effectiveReplacementPolicy = requireReplacementPolicy(replacementPolicy);
            }

            int physicalAddressBits = log2Exact(mainMemorySizeBytes);
            int wordOffsetBits = log2Exact(blockSizeBytes);
            int indexBits;

            if (effectiveMappingType == MappingType.DIRECT_MAPPED) {
                indexBits = log2Exact(cacheLineCount);
            } else if (effectiveMappingType == MappingType.FULLY_ASSOCIATIVE) {
                indexBits = 0;
            } else {
                indexBits = log2Exact(setCount);
            }

            int tagBits = physicalAddressBits - indexBits - wordOffsetBits;
            if (tagBits < 0) {
                throw new IllegalArgumentException("Invalid address split. Check the cache configuration.");
            }

            return new CacheConfiguration(
                    cacheSizeBytes,
                    mainMemorySizeBytes,
                    blockSizeBytes,
                    mappingType,
                    effectiveMappingType,
                    autoDetectedFullyAssociative,
                    cacheLineCount,
                    mainMemoryBlockCount,
                    associativity,
                    setCount,
                    effectiveReplacementPolicy,
                    physicalAddressBits,
                    wordOffsetBits,
                    indexBits,
                    tagBits
            );
        }

        long calculateTag(long blockNumber) {
            if (effectiveMappingType == MappingType.DIRECT_MAPPED) {
                return blockNumber / cacheLineCount;
            }
            if (effectiveMappingType == MappingType.FULLY_ASSOCIATIVE) {
                return blockNumber;
            }
            return blockNumber / setCount;
        }

        int calculateIndex(long blockNumber) {
            if (effectiveMappingType == MappingType.DIRECT_MAPPED) {
                return (int) (blockNumber % cacheLineCount);
            }
            if (effectiveMappingType == MappingType.FULLY_ASSOCIATIVE) {
                return 0;
            }
            return (int) (blockNumber % setCount);
        }

        String getEffectiveMappingDisplay() {
            if (autoDetectedFullyAssociative) {
                return effectiveMappingType + " (auto-detected)";
            }
            return effectiveMappingType.toString();
        }

        String getIndexLabel() {
            if (effectiveMappingType == MappingType.DIRECT_MAPPED) {
                return "Line Index";
            }
            return "Set Index";
        }

        String getIndexBitsLabel() {
            if (effectiveMappingType == MappingType.DIRECT_MAPPED) {
                return "Line Index Bits";
            }
            return "Set Index Bits";
        }

        private static long toBytes(long value, Unit unit, String fieldName) {
            if (value <= 0) {
                throw new IllegalArgumentException(fieldName + " must be greater than zero.");
            }
            if (value > Long.MAX_VALUE / unit.multiplier) {
                throw new IllegalArgumentException(fieldName + " is too large.");
            }
            return unit.toBytes(value);
        }

        private static ReplacementPolicy requireReplacementPolicy(ReplacementPolicy replacementPolicy) {
            if (replacementPolicy == null) {
                throw new IllegalArgumentException("Replacement policy is required for associative mapping.");
            }
            return replacementPolicy;
        }
    }

    static final class MemoryReference {
        final long address;
        final long blockNumber;
        final long wordOffset;

        MemoryReference(long address, long blockNumber, long wordOffset) {
            this.address = address;
            this.blockNumber = blockNumber;
            this.wordOffset = wordOffset;
        }
    }

    static final class AddressBreakdown {
        final long address;
        final String binaryAddress;
        final long blockNumber;
        final long tagValue;
        final int indexValue;
        final long wordOffsetValue;
        final String tagBinary;
        final String indexBinary;
        final String wordOffsetBinary;

        private AddressBreakdown(long address,
                                 String binaryAddress,
                                 long blockNumber,
                                 long tagValue,
                                 int indexValue,
                                 long wordOffsetValue,
                                 String tagBinary,
                                 String indexBinary,
                                 String wordOffsetBinary) {
            this.address = address;
            this.binaryAddress = binaryAddress;
            this.blockNumber = blockNumber;
            this.tagValue = tagValue;
            this.indexValue = indexValue;
            this.wordOffsetValue = wordOffsetValue;
            this.tagBinary = tagBinary;
            this.indexBinary = indexBinary;
            this.wordOffsetBinary = wordOffsetBinary;
        }

        static AddressBreakdown from(CacheConfiguration configuration, MemoryReference reference) {
            String binaryAddress = toPaddedBinary(reference.address, configuration.physicalAddressBits);
            long tagValue = configuration.calculateTag(reference.blockNumber);
            int indexValue = configuration.calculateIndex(reference.blockNumber);

            String tagBinary = extractBinarySegment(binaryAddress, 0, configuration.tagBits);
            String indexBinary = extractBinarySegment(binaryAddress, configuration.tagBits, configuration.indexBits);
            String wordOffsetBinary = extractBinarySegment(
                    binaryAddress,
                    configuration.tagBits + configuration.indexBits,
                    configuration.wordOffsetBits
            );

            return new AddressBreakdown(
                    reference.address,
                    binaryAddress,
                    reference.blockNumber,
                    tagValue,
                    indexValue,
                    reference.wordOffset,
                    tagBinary,
                    indexBinary,
                    wordOffsetBinary
            );
        }

        String getSplitDisplay() {
            return tagBinary + " | " + indexBinary + " | " + wordOffsetBinary;
        }
    }

    static final class ReferenceParser {
        static List<MemoryReference> parse(String input, CacheConfiguration configuration) {
            String trimmed = input == null ? "" : input.trim();
            if (trimmed.isEmpty()) {
                throw new IllegalArgumentException("Memory reference input cannot be empty.");
            }

            String[] tokens = trimmed.split("[,\\s]+");
            List<MemoryReference> references = new ArrayList<MemoryReference>();

            for (String token : tokens) {
                if (token == null || token.trim().isEmpty()) {
                    continue;
                }

                long address = parseNonNegativeLong(token.trim(), "Memory reference");
                if (address >= configuration.mainMemorySizeBytes) {
                    throw new IllegalArgumentException(
                            "Address " + address + " is outside valid range 0 to "
                                    + (configuration.mainMemorySizeBytes - 1) + "."
                    );
                }

                long blockNumber = address / configuration.blockSizeBytes;
                long wordOffset = address % configuration.blockSizeBytes;
                references.add(new MemoryReference(address, blockNumber, wordOffset));
            }

            if (references.isEmpty()) {
                throw new IllegalArgumentException("Please enter at least one memory reference.");
            }

            return references;
        }
    }

    static final class CacheLine {
        boolean valid;
        long tag;
        long blockNumber;
        long insertedTick;
        long lastUsedTick;
    }

    static final class CacheAccessResult {
        final boolean hit;
        final long tag;
        final int indexValue;
        final int wayIndex;
        final int globalLineIndex;
        final Long evictedBlockNumber;

        CacheAccessResult(boolean hit,
                          long tag,
                          int indexValue,
                          int wayIndex,
                          int globalLineIndex,
                          Long evictedBlockNumber) {
            this.hit = hit;
            this.tag = tag;
            this.indexValue = indexValue;
            this.wayIndex = wayIndex;
            this.globalLineIndex = globalLineIndex;
            this.evictedBlockNumber = evictedBlockNumber;
        }
    }

    static final class Cache {
        private final CacheConfiguration configuration;
        private final CacheLine[][] sets;
        private long tickCounter;

        Cache(CacheConfiguration configuration) {
            this.configuration = configuration;
            this.sets = new CacheLine[configuration.setCount][configuration.associativity];

            for (int set = 0; set < configuration.setCount; set++) {
                for (int way = 0; way < configuration.associativity; way++) {
                    sets[set][way] = new CacheLine();
                }
            }
        }

        CacheAccessResult access(long blockNumber) {
            tickCounter++;

            int indexValue = configuration.calculateIndex(blockNumber);
            long tag = configuration.calculateTag(blockNumber);

            if (configuration.effectiveMappingType == MappingType.DIRECT_MAPPED) {
                CacheLine line = sets[indexValue][0];

                if (line.valid && line.tag == tag) {
                    line.lastUsedTick = tickCounter;
                    return new CacheAccessResult(true, tag, indexValue, 0, indexValue, null);
                }

                Long evictedBlock = line.valid ? line.blockNumber : null;
                line.valid = true;
                line.tag = tag;
                line.blockNumber = blockNumber;
                line.insertedTick = tickCounter;
                line.lastUsedTick = tickCounter;

                return new CacheAccessResult(false, tag, indexValue, 0, indexValue, evictedBlock);
            }

            for (int way = 0; way < configuration.associativity; way++) {
                CacheLine line = sets[indexValue][way];
                if (line.valid && line.tag == tag) {
                    line.lastUsedTick = tickCounter;
                    return new CacheAccessResult(true, tag, indexValue, way, toGlobalLineIndex(indexValue, way), null);
                }
            }

            int targetWay = findTargetWay(indexValue);
            CacheLine targetLine = sets[indexValue][targetWay];
            Long evictedBlock = targetLine.valid ? targetLine.blockNumber : null;

            targetLine.valid = true;
            targetLine.tag = tag;
            targetLine.blockNumber = blockNumber;
            targetLine.insertedTick = tickCounter;
            targetLine.lastUsedTick = tickCounter;

            return new CacheAccessResult(
                    false,
                    tag,
                    indexValue,
                    targetWay,
                    toGlobalLineIndex(indexValue, targetWay),
                    evictedBlock
            );
        }

        private int findTargetWay(int setIndex) {
            for (int way = 0; way < configuration.associativity; way++) {
                if (!sets[setIndex][way].valid) {
                    return way;
                }
            }

            int victimWay = 0;
            long smallestValue = Long.MAX_VALUE;

            for (int way = 0; way < configuration.associativity; way++) {
                CacheLine line = sets[setIndex][way];
                long candidate = configuration.replacementPolicy == ReplacementPolicy.FIFO
                        ? line.insertedTick
                        : line.lastUsedTick;

                if (candidate < smallestValue) {
                    smallestValue = candidate;
                    victimWay = way;
                }
            }

            return victimWay;
        }

        private int toGlobalLineIndex(int setIndex, int wayIndex) {
            return (setIndex * configuration.associativity) + wayIndex;
        }

        CacheLine[][] snapshot() {
            CacheLine[][] copy = new CacheLine[configuration.setCount][configuration.associativity];

            for (int set = 0; set < configuration.setCount; set++) {
                for (int way = 0; way < configuration.associativity; way++) {
                    CacheLine source = sets[set][way];
                    CacheLine target = new CacheLine();
                    target.valid = source.valid;
                    target.tag = source.tag;
                    target.blockNumber = source.blockNumber;
                    target.insertedTick = source.insertedTick;
                    target.lastUsedTick = source.lastUsedTick;
                    copy[set][way] = target;
                }
            }

            return copy;
        }
    }

    static final class SimulationStep {
        final int stepNumber;
        final MemoryReference reference;
        final AddressBreakdown breakdown;
        final CacheAccessResult accessResult;
        final int hitsSoFar;
        final int missesSoFar;
        final CacheLine[][] cacheSnapshot;

        SimulationStep(int stepNumber,
                       MemoryReference reference,
                       AddressBreakdown breakdown,
                       CacheAccessResult accessResult,
                       int hitsSoFar,
                       int missesSoFar,
                       CacheLine[][] cacheSnapshot) {
            this.stepNumber = stepNumber;
            this.reference = reference;
            this.breakdown = breakdown;
            this.accessResult = accessResult;
            this.hitsSoFar = hitsSoFar;
            this.missesSoFar = missesSoFar;
            this.cacheSnapshot = cacheSnapshot;
        }
    }

    static final class SimulationResult {
        final CacheConfiguration configuration;
        final List<SimulationStep> steps;
        final int totalHits;
        final int totalMisses;

        SimulationResult(CacheConfiguration configuration,
                         List<SimulationStep> steps,
                         int totalHits,
                         int totalMisses) {
            this.configuration = configuration;
            this.steps = steps;
            this.totalHits = totalHits;
            this.totalMisses = totalMisses;
        }

        double getHitRate() {
            int total = totalHits + totalMisses;
            return total == 0 ? 0.0 : (double) totalHits / total;
        }

        double getMissRate() {
            int total = totalHits + totalMisses;
            return total == 0 ? 0.0 : (double) totalMisses / total;
        }
    }

    static final class Simulator {
        private final CacheConfiguration configuration;
        private final List<MemoryReference> references;

        Simulator(CacheConfiguration configuration, List<MemoryReference> references) {
            this.configuration = configuration;
            this.references = references;
        }

        SimulationResult run() {
            Cache cache = new Cache(configuration);
            List<SimulationStep> steps = new ArrayList<SimulationStep>();
            int hits = 0;
            int misses = 0;

            for (int i = 0; i < references.size(); i++) {
                MemoryReference reference = references.get(i);
                AddressBreakdown breakdown = AddressBreakdown.from(configuration, reference);
                CacheAccessResult result = cache.access(reference.blockNumber);

                if (result.hit) {
                    hits++;
                } else {
                    misses++;
                }

                steps.add(new SimulationStep(
                        i + 1,
                        reference,
                        breakdown,
                        result,
                        hits,
                        misses,
                        cache.snapshot()
                ));
            }

            return new SimulationResult(configuration, steps, hits, misses);
        }
    }

    static final class ConsoleApp {
        private final BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));

        void run() {
            try {
                printBanner();

                CacheConfiguration configuration = readConfiguration();
                List<MemoryReference> references = readReferences(configuration);

                printConfigurationSummary(configuration, references.size());
                printReferenceBreakdown(configuration, references);

                Simulator simulator = new Simulator(configuration, references);
                SimulationResult result = simulator.run();

                printSimulation(result);
                printFinalSummary(result);
            } catch (IOException e) {
                System.err.println("I/O error: " + e.getMessage());
            }
        }

        private void printBanner() {
            System.out.println("===============================================");
            System.out.println("         CACHE MEMORY SIMULATOR");
            System.out.println("===============================================");
            System.out.println("Memory references are interpreted as byte addresses.");
            System.out.println();
        }

        private CacheConfiguration readConfiguration() throws IOException {
            while (true) {
                try {
                    long cacheValue = promptPositiveLong("Enter cache size value: ");
                    Unit cacheUnit = promptUnit("Select cache size unit");

                    long memoryValue = promptPositiveLong("Enter main memory size value: ");
                    Unit memoryUnit = promptUnit("Select main memory size unit");

                    long blockValue = promptPositiveLong("Enter block size value: ");
                    Unit blockUnit = promptUnit("Select block size unit");

                    MappingType mappingType = promptMappingType();

                    Integer associativity = null;
                    ReplacementPolicy replacementPolicy = null;

                    if (mappingType == MappingType.SET_ASSOCIATIVE) {
                        associativity = promptPositiveInt("Enter associativity (lines per set): ");
                        replacementPolicy = promptReplacementPolicy();
                    } else if (mappingType == MappingType.FULLY_ASSOCIATIVE) {
                        replacementPolicy = promptReplacementPolicy();
                    }

                    return CacheConfiguration.create(
                            cacheValue,
                            cacheUnit,
                            memoryValue,
                            memoryUnit,
                            blockValue,
                            blockUnit,
                            mappingType,
                            associativity,
                            replacementPolicy
                    );
                } catch (IllegalArgumentException ex) {
                    System.out.println("Invalid configuration: " + ex.getMessage());
                    System.out.println("Please enter the configuration again.");
                    System.out.println();
                }
            }
        }

        private List<MemoryReference> readReferences(CacheConfiguration configuration) throws IOException {
            while (true) {
                String input = promptNonEmptyLine(
                        "Enter memory references as byte addresses separated by commas or spaces: "
                );
                try {
                    return ReferenceParser.parse(input, configuration);
                } catch (IllegalArgumentException ex) {
                    System.out.println("Invalid references: " + ex.getMessage());
                    System.out.println();
                }
            }
        }

        private void printConfigurationSummary(CacheConfiguration configuration, int referenceCount) {
            System.out.println();
            System.out.println("===============================================");
            System.out.println("CONFIGURATION SUMMARY");
            System.out.println("===============================================");
            System.out.println("Cache Size           : " + configuration.cacheSizeBytes + " Bytes");
            System.out.println("Main Memory Size     : " + configuration.mainMemorySizeBytes + " Bytes");
            System.out.println("Block Size           : " + configuration.blockSizeBytes + " Bytes");
            System.out.println("Cache Lines          : " + configuration.cacheLineCount);
            System.out.println("Main Memory Blocks   : " + configuration.mainMemoryBlockCount);
            System.out.println("Selected Mapping     : " + configuration.selectedMappingType);
            System.out.println("Effective Mapping    : " + configuration.getEffectiveMappingDisplay());
            System.out.println("Associativity        : " + configuration.associativity);
            System.out.println("Number of Sets       : " + configuration.setCount);
            System.out.println("Replacement Policy   : "
                    + (configuration.replacementPolicy == null ? "N/A" : configuration.replacementPolicy));
            System.out.println("Physical Addr Bits   : " + configuration.physicalAddressBits);
            System.out.println("Tag Bits             : " + configuration.tagBits);
            System.out.println(configuration.getIndexBitsLabel() + padLabel(configuration.getIndexBitsLabel()) + ": "
                    + configuration.indexBits);
            System.out.println("Word Offset Bits     : " + configuration.wordOffsetBits);
            System.out.println("Reference Count      : " + referenceCount);
            System.out.println();
        }

        private void printReferenceBreakdown(CacheConfiguration configuration, List<MemoryReference> references) {
            System.out.println("===============================================");
            System.out.println("ADDRESS BREAKDOWN");
            System.out.println("===============================================");

            for (int i = 0; i < references.size(); i++) {
                AddressBreakdown breakdown = AddressBreakdown.from(configuration, references.get(i));
                System.out.println("Reference " + (i + 1) + " -> Address " + breakdown.address);
                System.out.println("Binary Address       : " + breakdown.binaryAddress);
                System.out.println("Block Number         : " + breakdown.blockNumber);
                System.out.println("Split (T|I|W)        : " + breakdown.getSplitDisplay());
                System.out.println("Tag Bits             : " + breakdown.tagBinary + " (value " + breakdown.tagValue + ")");
                System.out.println(configuration.getIndexBitsLabel() + padLabel(configuration.getIndexBitsLabel())
                        + ": " + breakdown.indexBinary + " (value " + breakdown.indexValue + ")");
                System.out.println("Word Offset Bits     : " + breakdown.wordOffsetBinary
                        + " (value " + breakdown.wordOffsetValue + ")");
                System.out.println();
            }
        }

        private void printSimulation(SimulationResult result) {
            System.out.println("===============================================");
            System.out.println("STEP-BY-STEP SIMULATION");
            System.out.println("===============================================");

            for (SimulationStep step : result.steps) {
                printStep(result.configuration, step);
            }
        }

        private void printStep(CacheConfiguration configuration, SimulationStep step) {
            System.out.println("Step " + step.stepNumber);
            System.out.println("Address              : " + step.reference.address);
            System.out.println("Binary Address       : " + step.breakdown.binaryAddress);
            System.out.println("Block Number         : " + step.reference.blockNumber);
            System.out.println("Tag                  : " + step.breakdown.tagValue);
            System.out.println(configuration.getIndexLabel() + padLabel(configuration.getIndexLabel())
                    + ": " + step.breakdown.indexValue);
            System.out.println("Word Offset          : " + step.reference.wordOffset);
            System.out.println("Result               : " + (step.accessResult.hit ? "HIT" : "MISS"));

            if (!step.accessResult.hit) {
                if (step.accessResult.evictedBlockNumber == null) {
                    System.out.println("Action               : Loaded block " + step.reference.blockNumber + " into cache");
                } else {
                    System.out.println("Action               : Replaced block "
                            + step.accessResult.evictedBlockNumber + " with block " + step.reference.blockNumber);
                }
            } else {
                System.out.println("Action               : Cache line reused");
            }

            System.out.println("Hits So Far          : " + step.hitsSoFar);
            System.out.println("Misses So Far        : " + step.missesSoFar);
            System.out.println();
            System.out.print(buildCacheTable(configuration, step.cacheSnapshot));
            System.out.println();
        }

        private void printFinalSummary(SimulationResult result) {
            System.out.println("===============================================");
            System.out.println("FINAL RESULTS");
            System.out.println("===============================================");
            System.out.println("Total Hits           : " + result.totalHits);
            System.out.println("Total Misses         : " + result.totalMisses);
            System.out.println("Hit Rate             : " + formatPercentage(result.getHitRate()));
            System.out.println("Miss Rate            : " + formatPercentage(result.getMissRate()));
        }

        private Unit promptUnit(String message) throws IOException {
            System.out.println(message + ":");
            System.out.println("1. Bytes");
            System.out.println("2. KB");
            System.out.println("3. MB");
            return promptChoice("Choose unit: ", Unit.values());
        }

        private MappingType promptMappingType() throws IOException {
            System.out.println("Mapping technique:");
            System.out.println("1. Direct Mapped");
            System.out.println("2. Set Associative");
            System.out.println("3. Fully Associative");
            return promptChoice("Choose mapping technique: ", MappingType.values());
        }

        private ReplacementPolicy promptReplacementPolicy() throws IOException {
            System.out.println("Replacement policy:");
            System.out.println("1. LRU");
            System.out.println("2. FIFO");
            return promptChoice("Choose replacement policy: ", ReplacementPolicy.values());
        }

        private <T> T promptChoice(String prompt, T[] options) throws IOException {
            while (true) {
                String input = promptNonEmptyLine(prompt);
                try {
                    int choice = Integer.parseInt(input);
                    if (choice >= 1 && choice <= options.length) {
                        return options[choice - 1];
                    }
                } catch (NumberFormatException ignored) {
                }
                System.out.println("Please enter a number between 1 and " + options.length + ".");
            }
        }

        private long promptPositiveLong(String prompt) throws IOException {
            while (true) {
                String input = promptNonEmptyLine(prompt);
                try {
                    long value = Long.parseLong(input);
                    if (value > 0) {
                        return value;
                    }
                } catch (NumberFormatException ignored) {
                }
                System.out.println("Please enter a positive whole number.");
            }
        }

        private int promptPositiveInt(String prompt) throws IOException {
            while (true) {
                String input = promptNonEmptyLine(prompt);
                try {
                    int value = Integer.parseInt(input);
                    if (value > 0) {
                        return value;
                    }
                } catch (NumberFormatException ignored) {
                }
                System.out.println("Please enter a positive whole number.");
            }
        }

        private String promptNonEmptyLine(String prompt) throws IOException {
            while (true) {
                System.out.print(prompt);
                String input = reader.readLine();
                if (input == null) {
                    throw new IOException("Input stream closed before all values were provided.");
                }
                if (input != null && !input.trim().isEmpty()) {
                    return input.trim();
                }
                System.out.println("Input cannot be empty.");
            }
        }
    }

    private static String buildCacheTable(CacheConfiguration configuration, CacheLine[][] snapshot) {
        StringBuilder builder = new StringBuilder();
        builder.append("Cache State").append(System.lineSeparator());
        builder.append(repeat("-", 88)).append(System.lineSeparator());
        builder.append(String.format(
                Locale.US,
                "%-8s %-8s %-8s %-8s %-12s %-12s %-14s %-14s%n",
                "Line", "Set", "Way", "Valid", "Tag", "Block", "Inserted", "LastUsed"
        ));
        builder.append(repeat("-", 88)).append(System.lineSeparator());

        int lineNumber = 0;
        for (int set = 0; set < configuration.setCount; set++) {
            for (int way = 0; way < configuration.associativity; way++) {
                CacheLine line = snapshot[set][way];
                builder.append(String.format(
                        Locale.US,
                        "%-8d %-8d %-8d %-8s %-12s %-12s %-14s %-14s%n",
                        lineNumber++,
                        set,
                        way,
                        line.valid ? "Yes" : "No",
                        line.valid ? Long.toString(line.tag) : "-",
                        line.valid ? Long.toString(line.blockNumber) : "-",
                        line.valid ? Long.toString(line.insertedTick) : "-",
                        line.valid ? Long.toString(line.lastUsedTick) : "-"
                ));
            }
        }

        builder.append(repeat("-", 88)).append(System.lineSeparator());
        return builder.toString();
    }

    private static long parseNonNegativeLong(String text, String fieldName) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldName + " cannot be empty.");
        }

        try {
            long value = Long.parseLong(text.trim());
            if (value < 0) {
                throw new IllegalArgumentException(fieldName + " cannot be negative.");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(fieldName + " must be a valid whole number.");
        }
    }

    private static String toPaddedBinary(long value, int width) {
        String binary = Long.toBinaryString(value);
        if (binary.length() > width) {
            return binary.substring(binary.length() - width);
        }

        StringBuilder builder = new StringBuilder();
        for (int i = binary.length(); i < width; i++) {
            builder.append('0');
        }
        builder.append(binary);
        return builder.toString();
    }

    private static String extractBinarySegment(String binaryAddress, int start, int length) {
        if (length == 0) {
            return "-";
        }
        return binaryAddress.substring(start, start + length);
    }

    private static boolean isPowerOfTwo(long value) {
        return value > 0 && (value & (value - 1)) == 0;
    }

    private static void requirePowerOfTwo(long value, String fieldName) {
        if (!isPowerOfTwo(value)) {
            throw new IllegalArgumentException(fieldName + " must be a power of 2 for binary address splitting.");
        }
    }

    private static int log2Exact(long value) {
        if (!isPowerOfTwo(value)) {
            throw new IllegalArgumentException("Value " + value + " is not a power of 2.");
        }
        return Long.numberOfTrailingZeros(value);
    }

    private static String repeat(String value, int count) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < count; i++) {
            builder.append(value);
        }
        return builder.toString();
    }

    private static String formatPercentage(double value) {
        return String.format(Locale.US, "%.2f%%", value * 100.0);
    }

    private static String padLabel(String label) {
        int totalWidth = 20;
        int padding = totalWidth - label.length();
        if (padding < 1) {
            padding = 1;
        }

        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < padding; i++) {
            builder.append(' ');
        }
        return builder.toString();
    }
}
