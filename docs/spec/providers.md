# Provider model

Providers are Android APKs from a separate repository. Each declares one or more roles:

- `SEARCH_ENGINE`: unstructured discovery and ranked result pages.
- `CONTENT_SOURCE`: search or lookup plus a concrete readable or downloadable manifestation.
- `METADATA_ENGINE`: identifier-bound enrichment only.

| Extension | Roles | Routing policy |
| --- | --- | --- |
| Semantic Scholar | Search engine | Default free-text discovery, citation observations, and the citation graph |
| Crossref | Metadata engine | Exact normalized DOI only; never fuzzy discovery |
| arXiv | Content source | Phrase-aware title search plus exact identifier and version lookup, and manifestations |
| Europe PMC | Content source | Biomedical discovery, DOI, PMID, and PMCID lookup, and manifestations |
| OpenAlex | Content source | DOI, PMID, and OpenAlex ID lookup, first-page relevance search, and open-access PDF manifestations, without an API key |
| dblp | Search engine | Computer science discovery and dblp key details; electronic-edition links carry no license |
| OpenReview | Content source | Free-text article search, with the PDF link and license the API returns |
| INSPIRE-HEP | Content source | High-energy physics discovery, DOI and arXiv lookup, the citation graph, and open full-text manifestations with the license the API returns |

Each extension ships its own signed APK, version, release notes, and registry record from
[`PaperReader-sources`](https://github.com/ImAno177/PaperReader-sources), so a provider upgrade needs no host
rebuild. Semantic Scholar is the preferred natural-language engine. arXiv and Europe PMC also answer
discovery, so search works when Semantic Scholar is rate-limited or unavailable. OpenAlex pages past the first
result page only with an API key, which is not supported, so it returns one page.

## Federated search

- Exact DOI, arXiv, PMID, and PMCID requests go only to an extension that declares that identifier type.
  Metadata-only engines serve exact identifiers only.
- Free-text discovery uses the `DISCOVERY` capability. `SEARCH_ENGINE` owns preferred ranking, and content
  sources add authoritative records as a fallback. One provider's failure never cancels or hides another's
  results.
- Ranking order: exact identifier, exact title or main-title segment, anchored title phrase, broader text
  match, Semantic Scholar citation count, publication date, and stable record key.
- Results cluster only on exact canonical aliases and keep provider alternatives.
- Search keeps the eight most recent queries. The `All sources` and `Has results` filters show at most five
  matching recent-query rows.
- Each provider shows loading, success, or failure, with a retry action.
- A result card opens the same metadata preview as Library. Save or Open stays pinned below the scrolling
  preview. Provider aliases stay in the result and are not repeated in the preview.

## Citation graph

A source that declares `citation_graph` lists a paper's references and the papers that cite it. Paper details
show a Citations section, with References and Cited by, only while such a source is installed and enabled.
Among sources that can identify the paper, the host prefers search engines and breaks ties by source ID.

- The host names the paper by the source's record ID when the saved paper has one. Otherwise it uses its DOI,
  arXiv ID, PMID, or PMCID, in that order. A paper with none of them says so and makes no request.
- Each list loads 20 papers at a time and shows the source. Load more asks for the next page.
- A result opens the same preview as Search. Opening a list writes nothing to Room.
- Rate-limited, unavailable, and invalid responses show the source name and a Retry action. An empty list says
  the source has no records for the paper.

## Google-to-arXiv handoff

When installed providers return no match, Search may open a Google query limited to arXiv inside PaperReader.
Selecting an arXiv result closes the web surface and imports the exact identifier through the installed arXiv
source. The WebView's isolation is in [ARCHITECTURE.md](../ARCHITECTURE.md#google-search-webview). The app never
embeds an API key, bypasses Google's anti-abuse challenge, or treats snippets as paper metadata.

## Network policy

Treat all remote content as hostile. Use official HTTPS APIs, with an honest User-Agent and a contact where
required. Bound request time, body size, concurrency, redirects, and retries. Model offline, rate-limited,
unavailable, and invalid responses as typed outcomes. Respect `Retry-After`. Never retry a cancellation or
create a request storm.

Named constants in the code hold these bounds:

- Source extension requests time out after 35 s.
- Extension store fetches time out after 20 s and follow at most 3 redirects.
- APK downloads follow at most 5 redirects.
- Readable-paper assets run 4 requests at a time and retry up to 3 times. Backoff starts at 3 s, doubles per
  retry, and stops at 30 s.
