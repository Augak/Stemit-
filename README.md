# Stemit- — Legacy Vocal-Separation Project

This repository is an early project record for a local vocal-separation application. Its current README identifies the intended purpose but does not provide enough verified implementation, build, test or release information to describe it as a working application.

## Project identity

- **Repository:** [Augak/Stemit-](https://github.com/Augak/Stemit-)
- **Stated purpose:** Local vocal-separation application
- **Maintainer:** Kastine Augak

## Current status

**Unverified / not production-ready.**

The source has not yet been validated sufficiently to publish installation steps, supported Android versions, model requirements, audio-processing capabilities or release instructions. No feature should be advertised as available until it has been found in the source and tested.

This repository is distinct from the other Stemit work:

- [Stemit](https://github.com/Augak/Stemit) — Android application project with its own application documentation and release history.
- [Stemit Studio PWA](https://github.com/Augak/stemit-pwa) — browser-based audio workspace. Its current extraction mode is stereo centre/side processing, not AI source separation.

Do not assume that code, models, builds or releases are shared between these repositories.

## Verification required before a release

1. Inspect the complete source tree and identify the actual application entry point.
2. Record the language, framework, dependencies and supported runtime.
3. Document a reproducible local build and test process.
4. Verify that any separation model is present, correctly licensed and processed locally as claimed.
5. Test imported audio, output files, error handling and memory use on physical Android devices where applicable.
6. Document known limitations and privacy behaviour.
7. Publish a release only after the checks above pass.

## Security

Do not commit model-provider credentials, signing keys, private audio or other secrets. Treat audio and generated stems as user data and explain where processing and storage occur.

## Release policy

No version or downloadable build is declared by this README. A future release must identify the exact tested commit, supported devices, model and licence, installation steps, test results and known limitations.
