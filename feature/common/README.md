# :feature:common

## Module dependency graph

```mermaid
%%{
  init: {
    'theme': 'neutral'
  }
}%%

graph TB
  subgraph :feature
    :feature:common["common"]
  end
  subgraph :domain
    :domain:model["model"]
  end

  :feature:common --> :domain:model

classDef kotlin-multiplatform fill:#C792EA,stroke:#fff,stroke-width:2px,color:#fff;
class :feature:common kotlin-multiplatform
class :domain:model kotlin-multiplatform

```
