# Cache Memory Simulator

A console-based Java program that simulates cache memory behavior for byte-addressed memory references.

It lets you configure cache size, main memory size, block size, mapping technique, associativity, and replacement policy, then runs a step-by-step simulation showing hits, misses, address breakdown, and cache state after every access.

## Features

- Supports direct mapped, set associative, and fully associative cache mapping
- Supports `LRU` and `FIFO` replacement policies for associative caches
- Accepts memory references as byte addresses
- Validates cache and memory configuration before running
- Breaks each address into tag, index, and word offset bits
- Prints a detailed cache table after every simulation step
- Shows final hit rate and miss rate

## Requirements

- Java 8 or later

## Compile

```bash
javac CacheMemorySimulator.java
```

## Run

```bash
java CacheMemorySimulator
```

## What The Program Asks For

When you start the simulator, it asks for:

1. Cache size value and unit
2. Main memory size value and unit
3. Block size value and unit
4. Mapping technique
5. Associativity, if set associative is selected
6. Replacement policy, if associative mapping is selected
7. Memory references as byte addresses separated by spaces or commas

## Supported Units

- Bytes
- KB
- MB

## Mapping Options

- Direct Mapped
- Set Associative
- Fully Associative

## Replacement Policies

- LRU
- FIFO

## Example

```text
Enter cache size value: 16
Choose unit: 1
Enter main memory size value: 64
Choose unit: 1
Enter block size value: 4
Choose unit: 1
Choose mapping technique: 1
Enter memory references as byte addresses separated by commas or spaces: 0 4 8 0 16 4
```

The simulator will then print:

- A configuration summary
- Address-by-address binary breakdown
- Step-by-step cache hits and misses
- Cache contents after every access
- Final totals, hit rate, and miss rate

## Input Rules

- Cache size, main memory size, and block size must be positive
- Block size cannot be larger than cache size or main memory size
- Cache size must be a multiple of block size
- Main memory size must be a multiple of block size
- Main memory size and block size must be powers of two
- For direct mapped mode, the number of cache lines must be a power of two
- For set associative mode, associativity must divide the total number of cache lines
- Memory references must be within the valid main memory address range

## File

- `CacheMemorySimulator.java` contains the full simulator and console UI
