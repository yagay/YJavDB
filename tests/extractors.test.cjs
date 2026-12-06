const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const root = path.join(__dirname, '../app/src/main/assets');
function run(file, document, url='https://javdb.com/v/abc') {
  const location = {href:url};
  const script = fs.readFileSync(path.join(root, file), 'utf8');
  return JSON.parse(vm.runInNewContext(script, {document, location, URL, Map, Set}, {timeout:1000}));
}
const uri='magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567';
const elem=(attributes,text='高清 中文字幕 1.5 GiB')=>({
  innerText:text, title:'', getAttribute:k=>attributes[k]||null,
  closest:()=>({innerText:text}), parentElement:null
});
const magnets=run('extract_magnets.js',{
 querySelectorAll:()=>[elem({href:uri}),elem({'data-clipboard-text':uri})]
});
assert.equal(magnets.length,1);
assert.equal(magnets[0].size,'1.5 GiB');
assert.equal(magnets[0].uri,uri);
const datedMagnet=elem({href:uri},'file 1.5 GiB');
datedMagnet.closest=()=>({innerText:'file 1.5 GiB 2026-12-06',
 querySelectorAll:selector=>selector.startsWith('time,')?[{innerText:'2026-12-06',getAttribute:()=>null}]:[datedMagnet]});
const dated=run('extract_magnets.js',{querySelectorAll:()=>[datedMagnet,elem({href:uri},'LTX')]});
assert.equal(dated[0].date,'2026-12-06');
assert.equal(magnets[0].date,'');
const wrong=run('extract_magnets.js',{querySelectorAll:()=>[elem({href:'javascript:alert(1)'})]});
assert.equal(wrong.length,0);
const ed2k=elem({href:'ed2k://file/LTX'},'LTX');
const mixedMagnet=elem({href:uri},'ordinary magnet');
mixedMagnet.closest=()=>({innerText:'ordinary magnet LTX',querySelectorAll:()=>[mixedMagnet,ed2k]});
const mixedLinks=run('extract_magnets.js',{querySelectorAll:()=>[mixedMagnet,ed2k]});
assert.equal(mixedLinks.length,1);
assert.equal(mixedLinks[0].label,'ordinary magnet');
const clipboardMagnet=run('extract_magnets.js',{querySelectorAll:()=>[elem({href:'#','data-magnet':uri})]});
assert.equal(clipboardMagnet.length,1);
const nav=run('extract_navigation.js',{
 querySelectorAll:()=>[
   {getAttribute:k=>k==='href'?'/actors':'',textContent:'演员'},
   {getAttribute:k=>k==='href'?'https://evil.example/cat':'',textContent:'站外'},
 ]
});
assert.equal(nav.links.length,1);
assert.equal(nav.links[0].url,'https://javdb.com/actors');
console.log('PASS: magnet extraction, malformed links, same-site navigation');

const imageNode = {
 getAttribute: key => ({'data-original':'//c0.jdbstatic.com/covers/test.jpg',src:'data:image/gif;base64,placeholder'})[key] || null,
 currentSrc:'',
};
const anchorCard = {
 getAttribute: key => key === 'href' ? '/v/abcd12' : key === 'title' ? 'ABP-123 Test' : null,
 matches: sel => sel === 'a[href]',
 querySelector: sel => {
   if (sel === '.cover img, .cover-image img, img') return imageNode;
   if (sel === '.video-title, .title, .movie-title, .uid') return {textContent:'ABP-123 Film'};
   if (sel === '.video-title strong, .uid') return {textContent:'ABP-123'};
   return null;
 },
 textContent: 'ABP-123 Film'
};
const cards = run('extract_cards.js',{
 querySelectorAll:()=>[anchorCard],
 querySelector:()=>null,
 title:'JavDB page'
}, 'https://javdb.com/');
assert.equal(cards.items.length,1,'anchor card must be detected');
assert.equal(cards.items[0].url,'https://javdb.com/v/abcd12');
assert.equal(cards.items[0].cover,'https://c0.jdbstatic.com/covers/test.jpg');
assert.equal(cards.missingCovers,0);
console.log('PASS: JavDB anchor cards, lazy covers and magnet links');


// Desktop page uses <strong> field labels and sibling .value nodes, not colon text.
const blocks = [
  ['番號','ABC-123'],
  ['日期','2026-01-02'],
  ['片商','Example Studio'],
  ['演員','Sample Actor'],
  ['時長','120 分鐘'],
].map(([label,value])=>({
  querySelector: selector => {
    if(selector==='strong, .label, .panel-label') return {textContent:label};
    if(selector==='.value, .panel-value') return {textContent:value};
    return null;
  },
  textContent:label + ' ' + value
}));
const desktopDoc = {
 title: 'ABC-123 example',
 querySelector: selector => {
   if(selector==='.video-meta-panel h2.title') return {textContent:'ABC-123 example'};
   if(selector==='.movie-panel-info') return {innerText:'ABC-123 example',textContent:'ABC-123 example'};
   return null;
 },
 querySelectorAll: selector => {
   if(selector.startsWith('.movie-panel-info .panel-block')) return blocks;
   return [];
 }
};
const desktop=run('extract_details.js',desktopDoc,'https://javdb.com/v/abc123?ref=page');
assert.equal(desktop.code,'ABC-123');
assert.equal(desktop.releaseDate,'2026-01-02');
assert.equal(desktop.studio,'Example Studio');
assert.equal(desktop.actors,'Sample Actor');
assert.equal(desktop.duration,'120 分鐘');
console.log('PASS: desktop full-page metadata labels and values');


const actorPhoto = {getAttribute: attr => attr === 'data-original' ? '//c0.jdbstatic.com/actors/avatar.jpg' : null};
const actorCard = {
  getAttribute: attr => attr === 'href' ? '/actors/xyz' : null,
  closest: selector => {
    if (selector.startsWith('header')) return null;
    if (selector.startsWith('.box')) return actorCard;
    return null;
  },
  querySelector: selector => {
    if (selector === 'img') return actorPhoto;
    if (selector === '.name, .title, .actor-name, .label') return {textContent:'Actor Example'};
    return null;
  },
  textContent:'Actor Example'
};
const directory=run('extract_directory.js',{
  querySelectorAll:()=>[actorCard],
},'https://javdb.com/actors');
assert.equal(directory.items.length,1);
assert.equal(directory.items[0].url,'https://javdb.com/actors/xyz');
assert.equal(directory.items[0].cover,'https://c0.jdbstatic.com/actors/avatar.jpg');
console.log('PASS: native entity directory source extraction');


// Verify desktop GET dropdown preserves existing active query filters.
const formSelect = {
 name: 'sort',
 disabled: false,
 tagName: 'SELECT',
 options: [
   {value:'recent',textContent:'最近',selected:false},
   {value:'rating',textContent:'评分',selected:true}
 ],
 getAttribute: key => key === 'aria-label' ? '排序' : null,
 closest:()=>null
};
const form = {
 getAttribute: key => ({method:'get',action:'/tags'})[key] || null,
 querySelectorAll:()=>[formSelect]
};
const filtersDoc = {
 querySelectorAll: selector => {
   if (selector==='form') return [form];
   return [];
 },
 querySelector:()=>null
};
const filters=run('extract_filters.js',filtersDoc,'https://javdb.com/tags?c2=5&sort=recent');
const sortGroup=filters.groups.find(g=>g.title==='排序');
assert.ok(sortGroup,'desktop GET dropdown should appear as native sort options');
assert.equal(sortGroup.links.length,2);
assert.ok(sortGroup.links[1].selected);
assert.ok(sortGroup.links[1].url.includes('c2=5'),'existing filters must be preserved');
assert.ok(sortGroup.links[1].url.includes('sort=rating'),'selected sort must be encoded');
console.log('PASS: desktop form sorting and existing-filter preservation');


// Detail previews must never swallow unrelated .tile-images cards; recommendations
// must come from the "你可能也喜歡" heading's own section.
const sampleImg = {
  tagName:'IMG', currentSrc:'',
  getAttribute:k=> k==='data-src' ? 'https://cdn.example.com/sample_01.jpg' : null,
  closest:()=>null
};
const sampleLink = {
  tagName:'A', getAttribute:k=>k==='href'?'https://cdn.example.com/sample_01_large.jpg':null,
  querySelector:sel=>sel==='img'?sampleImg:null,
  closest:()=>null
};
const sampleContainer = {querySelectorAll:()=>[sampleLink]};
const recommendationImg = {
  tagName:'IMG',currentSrc:'',
  getAttribute:k=>k==='data-original'?'https://cdn.example.com/recommendation_cover.jpg':null
};
const recommendationLink = {
  tagName:'A', textContent:'ABC-456 recommended', 
  getAttribute:k=>k==='href'?'/v/recommend456':k==='title'?'ABC-456 recommended':null,
  querySelector:sel=>sel==='img'?recommendationImg:null,
  closest:()=>null
};
const recommendationRoot = {querySelectorAll:()=>[recommendationLink]};
const recommendationHeading = {
  textContent:'你可能也喜歡',
  closest:()=>null,
  parentElement:recommendationRoot,
  nextElementSibling:null
};
const detailDocument = {
  querySelector:()=>null,
  querySelectorAll:selector=>{
    if(selector==='.preview-images') return [sampleContainer];
    if(selector.includes('h1, h2, h3')) return [recommendationHeading];
    return [];
  }
};
const extraResults=run('extract_detail_extras.js',detailDocument,'https://javdb.com/v/source123');
assert.equal(extraResults.previews.length,1);
assert.equal(extraResults.previews[0],'https://cdn.example.com/sample_01_large.jpg');
assert.equal(extraResults.recommendations.length,1);
assert.equal(extraResults.recommendations[0].url,'https://javdb.com/v/recommend456');
assert.equal(extraResults.related.length,0);
console.log('PASS: screenshot-only previews and headed recommendations');

const unrelatedImageOnly = {
  querySelector:()=>null,
  querySelectorAll:selector=>{
    // Previous broad .tile-images query would incorrectly include this item.
    if(selector.includes('.tile-images a') && selector.includes('.sample-images a'))
      return [recommendationLink];
    return [];
  }
};
const unrelatedResult=run('extract_detail_extras.js',unrelatedImageOnly,'https://javdb.com/v/source123');
assert.equal(unrelatedResult.previews.length,0);
console.log('PASS: unrelated tile pictures excluded from previews');


// Film metadata must be scoped to the movie info panel, not global recommendations
// or navbar links; SEO description is not a film synopsis.
const fakeLink = (url,title)=>({
  textContent:title,
  getAttribute:k=>k==='href'?url:k==='title'?title:null
});
const actorLink=fakeLink('/actors/current-person','Current actor');
const tagLink=fakeLink('/tags/current-tag','Current tag');
const extraneous=[fakeLink('/actors/other','Unrelated actor'),fakeLink('/tags/random','Random tag')];
const panel = {querySelectorAll: selector=>selector==='a[href]'?[actorLink,tagLink]:[]};
const scopedDoc = {
  querySelector: selector=>{
    if(selector==='.movie-panel-info, .video-meta-panel, .video-detail .movie-panel-info')return panel;
    if(selector==='meta[name="description"]')return {getAttribute:()=> 'An magnet links sharing website for adult movies'};
    return null;
  },
  querySelectorAll: selector=>{
    if(selector.includes('h1, h2, h3'))return [];
    if(selector==='a[href]')return extraneous;
    return [];
  },
  title:'ABC-123 title'
};
const strictExtras=run('extract_detail_extras.js',scopedDoc,'https://javdb.com/v/abc123');
const actorSection=strictExtras.sections.find(s=>s.title==='演员');
assert.equal(actorSection.links.length,1);
assert.equal(actorSection.links[0].title,'Current actor');
assert.equal(strictExtras.sections.find(s=>s.title==='标签').links[0].title,'Current tag');
assert.ok(!JSON.stringify(strictExtras.sections).includes('Unrelated actor'));
const strictDetails=run('extract_details.js',scopedDoc,'https://javdb.com/v/abc123');
assert.equal(strictDetails.description,'','Generic SEO description must not be displayed');
assert.equal(strictDetails.excerpt,'','Whole info panel is not a synopsis');
console.log('PASS: scoped film links and no global SEO synopsis');
const queryTag=fakeLink('/tags?c2=5','Query tag');
const bareTag=fakeLink('/tags','All tags');
const otherTagLink=fakeLink('https://evil.example/tags?c2=5','External tag');
const secondPanel={querySelectorAll:sel=>sel==='a[href]'?[queryTag,bareTag,otherTagLink]:[]};
const plainTagValue={textContent:'Plain A、Plain B',querySelectorAll:()=>[]};
const labelBlock={textContent:'類別：Plain A、Plain B',querySelector:sel=>
  sel==='strong, .label, .panel-label'?{textContent:'類別:'}:sel==='.value, .panel-value'?plainTagValue:null};
const queryTagDoc={...scopedDoc,querySelectorAll:sel=>{
  if(sel==='.movie-panel-info, .video-meta-panel, .video-detail .movie-panel-info')return [panel,secondPanel];
  if(sel.startsWith('.movie-panel-info .panel-block'))return [labelBlock];
  return [];
}};
const queryExtra=run('extract_detail_extras.js',queryTagDoc);
assert.deepEqual(queryExtra.sections.find(s=>s.title==='标签').links.map(x=>x.title),['Current tag','Query tag']);
const queryDetails=run('extract_details.js',queryTagDoc);
assert.deepEqual(queryDetails.tags,['Current tag','Query tag','Plain A','Plain B']);
console.log('PASS: query-route detail tags, multiple metadata panels, plain tags and unrelated link exclusion');
const preservedBlock={textContent:'演員：Example Actor',querySelector:sel=>
  sel==='strong, .label, .panel-label'?{textContent:'演員:'}:sel==='.value, .panel-value'?{textContent:'Example Actor'}:null};
const brokenTagPanel={querySelectorAll:()=>{throw new Error('tag DOM unavailable')}};
const partialTagDoc={...queryTagDoc,querySelectorAll:sel=>{
  if(sel==='.movie-panel-info, .video-meta-panel, .video-detail .movie-panel-info')return [brokenTagPanel];
  if(sel.startsWith('.movie-panel-info .panel-block'))return [preservedBlock];
  return [];
}};
assert.equal(run('extract_details.js',partialTagDoc).actors,'Example Actor');
const partialExtra=run('extract_detail_extras.js',partialTagDoc);
assert.equal(partialExtra.sections.find(s=>s.title==='演员').links[0].title,'Current actor');
console.log('PASS: tag failures do not erase existing detail metadata');
const layoutWrapper={};
const restoredActor={...fakeLink('/actors/person1','Actor name'),closest:()=>layoutWrapper};
const restoredMaker=fakeLink('/makers?maker=1','Maker name');
const restoredSeries={textContent:'Series name',getAttribute:k=>k==='href'?'#':k==='data-url'?'/series/s1':null};
const unrelatedInside={...fakeLink('/actors/wrong','Wrong actor'),closest:()=>({inside:true})};
const metadataPanel={contains:n=>n.inside===true,querySelectorAll:s=>
  s==='a[href]'?[restoredActor,restoredMaker,unrelatedInside]:s.startsWith('a[data-href]')?[restoredSeries]:[]};
const restoredDoc={...scopedDoc,querySelector:s=>s==='.movie-panel-info, .video-meta-panel, .video-detail .movie-panel-info'?metadataPanel:null,querySelectorAll:()=>[]};
const restored=run('extract_detail_extras.js',restoredDoc);
assert.deepEqual(restored.sections.find(s=>s.title==='演员').links.map(x=>x.title),['Actor name']);
assert.equal(restored.sections.find(s=>s.title==='制作商').links[0].url,'https://javdb.com/makers?maker=1');
assert.equal(restored.sections.find(s=>s.title==='系列').links[0].url,'https://javdb.com/series/s1');
console.log('PASS: restore original entity links, query routes and data-url targets');


// Actual /tags category groups use a selected .tag with delete button. The
// delete URL must remove only the active tag, preserving other categories.
const toggleDelete = {
  getAttribute: key => key === 'onclick'
    ? "window.location.href='/tags?c2=5&c10=1'" : null,
};
const selectedTag = {
  textContent:'Selected A',
  classList:{contains: name=>name==='is-info'},
  querySelector:sel=>sel==='button.delete'?toggleDelete:null,
  getAttribute:()=>null,
};
const otherTag = {
  textContent:'Other B',
  classList:{contains:()=>false},
  querySelector:()=>null,
  getAttribute:key=>key==='href'?'/tags?c2=5,6&c10=1':null,
};
const tagGroup = {
  getAttribute:key=>key==='data-cid'?'2':null,
  querySelector:sel=>sel==='strong'?{textContent:'主题：'}:null,
  querySelectorAll:()=>[selectedTag,otherTag]
};
const tagsDoc = {
  querySelectorAll:sel=>sel==='dt.tag-category'?[tagGroup]:[],
  querySelector:()=>null
};
const actualTags=run('extract_filters.js',tagsDoc,'https://javdb.com/tags?c2=5,7&c10=1');
assert.equal(actualTags.groups.length,1);
assert.equal(actualTags.groups[0].title,'主题');
assert.equal(actualTags.groups[0].links[0].selected,true);
assert.equal(actualTags.groups[0].links[0].url,'https://javdb.com/tags?c2=5&c10=1');
assert.equal(actualTags.groups[0].links[1].selected,false);
assert.equal(actualTags.groups[0].links[1].url,'https://javdb.com/tags?c2=5,6&c10=1');
console.log('PASS: real tag-category DOM, selected-tag removal, other filters retained');


// Regression: a global navigation anchor targeting /actors must not appear as
// Censored filter, and a tag option must remain on /tags.
const badLink={
 textContent:'Censored',
 getAttribute:key=>key==='href'?'/actors':null
};
const goodLink={
 textContent:'Censored',
 getAttribute:key=>key==='href'?'/tags?c10=1':null
};
const navTagNode={
 querySelector:()=>({textContent:'分类'}),
 getAttribute:()=>null,
 className:'tabs',
 closest:()=>null,
 querySelectorAll:()=>[badLink,goodLink]
};
const fallbackTagDocument={
 querySelector:()=>null,
 querySelectorAll:selector=>selector==='dt.tag-category'?[]:
    selector.includes('.filter-panel')?[navTagNode]:[]
};
const strictTagFilters=run('extract_filters.js',fallbackTagDocument,'https://javdb.com/tags');
assert.equal(strictTagFilters.groups.length,0,'Tag page must not fall back to navigation tabs');
const ordinaryFilters=run('extract_filters.js',fallbackTagDocument,'https://javdb.com/');
assert.ok(ordinaryFilters.groups.flatMap(g=>g.links).every(link=>!link.url.endsWith('/actors')),
  'Actor route must never be exposed as a category filter');
console.log('PASS: Censored cannot accidentally navigate to actors via filter bar');


// Even a broken/mis-associated entry inside dt.tag-category must never send
// a Censored tag action to /actors.
const badCategoryNode={
 textContent:'Censored',
 classList:{contains:()=>false},
 querySelector:()=>null,
 getAttribute:k=>k==='href'?'/actors':null,
};
const badCategoryGroup={
 getAttribute:k=>k==='data-cid'?'10':null,
 querySelector:sel=>sel==='strong'?{textContent:'类别'}:null,
 querySelectorAll:()=>[badCategoryNode]
};
const badCategoryDoc={
 querySelectorAll:sel=>sel==='dt.tag-category'?[badCategoryGroup]:[],
 querySelector:()=>null,
};
const blockedCensored=run('extract_filters.js',badCategoryDoc,'https://javdb.com/tags');
assert.equal(blockedCensored.groups.length,0);
console.log('PASS: invalid Censored actor destination blocked inside tag-category');


// Main navigation must exclude content categories and misleading /actors routes.
// Actor itself remains a valid site-section link.
const menuAnchors = [
 {textContent:'Censored',getAttribute:k=>k==='href'?'/actors':null},
 {textContent:'Censored',getAttribute:k=>k==='href'?'/tags?c10=1':null},
 {textContent:'演员',getAttribute:k=>k==='href'?'/actors':null},
 {textContent:'排行榜',getAttribute:k=>k==='href'?'/rankings':null},
];
const navDoc = {
 querySelectorAll: selector=> selector.startsWith('header a[href]')?menuAnchors:[]
};
const navParsed=run('extract_navigation.js',navDoc,'https://javdb.com/');
assert.equal(navParsed.links.length,2);
assert.equal(navParsed.links[0].title,'演员');
assert.equal(navParsed.links[0].url,'https://javdb.com/actors');
assert.equal(navParsed.links[1].title,'排行榜');
assert.equal(navParsed.links.some(l=>l.title==='Censored'),false);
console.log('PASS: site sections exclude Censored category and retain actors correctly');

assert.equal(navParsed.categories.length,1);
assert.equal(navParsed.categories[0].url,'https://javdb.com/tags?c10=1');
const many = Array.from({length:125}, (_,i)=>({
  textContent:'Option '+i, classList:{contains:()=>false}, querySelector:()=>null,
  getAttribute:k=>k==='href'?'/tags?choice='+i:null
}));
const sibling = {tagName:'DD',querySelectorAll:()=>many,nextElementSibling:null};
const largeGroup = {getAttribute:()=>null,querySelector:()=>({textContent:'Large'}),
  querySelectorAll:()=>[],nextElementSibling:sibling};
const large = run('extract_filters.js',{
  querySelectorAll:s=>s==='dt.tag-category'?[largeGroup]:[]
},'https://javdb.com/tags');
assert.equal(large.groups[0].links.length,125);
const groupList = Array.from({length:35},(_,i)=>({
  ...largeGroup,querySelector:()=>({textContent:'Group '+i})
}));
const multi = run('extract_filters.js',{
  querySelectorAll:s=>s==='dt.tag-category'?groupList:[]
},'https://javdb.com/tags');
assert.equal(multi.groups.length,35);
console.log('PASS: separate navigation categories, sibling dd, 125 options and 35 groups');


// A nested definition-list group and a grouped select must retain all levels.
const parentNode = (name, parentElement = null) => ({
  parentElement, matches:()=>true, getAttribute:key=>key==='aria-label'?name:null,
  children:[]
});
const topLevel = parentNode('Parent');
const midLevel = parentNode('Child', topLevel);
const nestedGroup = {...largeGroup, parentElement:midLevel, querySelector:()=>({textContent:'Grandchild'})};
const nestedResult = run('extract_filters.js', {
  querySelectorAll:selector=>selector==='dt.tag-category'?[nestedGroup]:[]
}, 'https://javdb.com/tags');
assert.deepEqual(nestedResult.groups[0].path,['Parent','Child','Grandchild']);
assert.equal(nestedResult.groups[0].id,'tag:Grandchild');
assert.equal(nestedResult.groups[0].links.length,125);
const selectGroup = {tagName:'OPTGROUP',label:'Subgroup'};
const groupedSelect = {...formSelect, parentElement:topLevel,
 options:formSelect.options.map(option=>({...option,parentElement:selectGroup}))};
const groupedResult = run('extract_filters.js',{
 querySelectorAll:selector=>selector==='form'?[{...form,querySelectorAll:()=>[groupedSelect]}]:[]
},'https://javdb.com/tags');
assert.deepEqual(groupedResult.groups[0].path,['Parent','排序','Subgroup']);
assert.equal(groupedResult.groups[0].role,'SORT');
console.log('PASS: named DOM ancestors and explicit optgroup retain hierarchy');

const nestedMenuAnchor = {...menuAnchors[3], parentElement:midLevel};
const nestedMenu = run('extract_navigation.js',{
 querySelectorAll:()=>[nestedMenuAnchor]
}, 'https://javdb.com/');
assert.deepEqual(nestedMenu.links[0].path,['Parent','Child']);
console.log('PASS: nested navigation retains parent path');

const paginationNode=(href,title)=>({textContent:title,hasAttribute:()=>false,getAttribute:k=>k==='href'?href:null});
const pager=run('extract_pagination.js',{
 querySelector:s=>s.includes('rel="next"')?paginationNode('/catalog?page=3','Next'):paginationNode('/catalog?page=1','Prev'),
 querySelectorAll:()=>[paginationNode('/catalog?page=1','1'),paginationNode('/catalog?page=3','3'),paginationNode('https://example.com/catalog?page=4','4')]
},'https://javdb.com/catalog?page=2');
assert.equal(pager.pages.length,2);
assert.equal(pager.next,'https://javdb.com/catalog?page=3');
assert.equal(pager.previous,'https://javdb.com/catalog?page=1');
assert.equal(sortGroup.links[0].kind,'SORT');
assert.equal(actualTags.groups[0].links[0].kind,'MULTIPLE');
console.log('PASS: typed controls and explicit pagination');


// Home controls distinguish UI layout, actual list tabs, filtering and sorting.
const homeNode=(title,href,group,selected=false)=>({
  textContent:title,getAttribute:k=>k==='href'?href:null,
  matches:()=>selected,closest:selector=>selector.startsWith('header')?null:
    selector.startsWith('.tabs')?(group==='tab'?{}:null):
    selector.startsWith('.sort')?(group==='sort'?{}:null):null
});
const homeControls=run('extract_home_options.js',{
  querySelectorAll:()=>[
    homeNode('All','/?type=all','tab',true),
    homeNode('Category','/?type=other','tab'),
    homeNode('Available','/?status=ready','filter'),
    homeNode('Sorted by date','/?sort=date','sort'),
    homeNode('Large Cover','/?layout=large','filter'),
    homeNode('Page 2','/?page=2','filter'),
    homeNode('External','https://example.com/','filter')
  ]
},'https://javdb.com/');
assert.equal(homeControls.tabs.length,2);
assert.equal(homeControls.filters.length,1);
assert.equal(homeControls.sorting.length,1);
console.log('PASS: home options separate navigation, filtering, sorting and native layout');


const diagnosticNode = (href, privateNode=false) => ({
  tagName:'A',classList:['button'],getAttribute:k=>k==='href'?href:null,
  hasAttribute:()=>false,matches:()=>false,
  closest:selector=>selector.startsWith('form')?(privateNode?{}:null):null
});
const diagnostic = run('diagnose_page_structure.js',{
  querySelectorAll:()=>[
    diagnosticNode('/catalog?sort=latest&filter=privateValue'),
    diagnosticNode('/login?token=SECRET'),
    diagnosticNode('/catalog?secret=hidden',true)
  ]
},'https://javdb.com/catalog?q=privateSearch');
assert.equal(diagnostic.controls.length,1);
assert.equal(diagnostic.controls[0].target.route,'/catalog');
assert.ok(diagnostic.controls[0].target.queryKeys.includes('sort'));
assert.ok(!JSON.stringify(diagnostic).includes('privateValue'));
assert.ok(!JSON.stringify(diagnostic).includes('privateSearch'));
assert.ok(!JSON.stringify(diagnostic).includes('SECRET'));
assert.ok(run('diagnose_page_structure.js',{},'https://javdb.com/login').excluded);
console.log('PASS: page structure diagnostics exclude private controls and parameter values');
const categoryGroup = {}, alternateGroup = {};
const scopedHomeNode = (title, href, group, container) => {
  const node = homeNode(title, href, group);
  const closest = node.closest;
  node.closest = selector => selector === '.tabs,[role="tablist"]' && group === 'tab'
    ? container : closest(selector);
  node.parentElement = container;
  return node;
};
const liveShape = run('extract_home_options.js', {
  querySelectorAll: () => [
    scopedHomeNode('All', '/', 'tab', categoryGroup),
    scopedHomeNode('Category', '/censored', 'tab', categoryGroup),
    scopedHomeNode('Other group', '/western', 'tab', alternateGroup),
    scopedHomeNode('Sign in', '/login', 'tab', categoryGroup),
    scopedHomeNode('Off origin', 'https://javdb.com:444/anime', 'tab', categoryGroup),
    scopedHomeNode('Date 排序', '/?order=date', 'filter', {}),
    scopedHomeNode('Filter', 'javascript:;', 'filter', {}),
    scopedHomeNode('Size', '/?layout=large', 'filter', {}),
    scopedHomeNode('Filter A', '/?status=a', 'filter', categoryGroup),
    { ...scopedHomeNode('Filter B', '/?status=b', 'filter', alternateGroup),
      matches: selector => selector.includes('aria-disabled') }
  ]
}, 'https://javdb.com/');
assert.deepEqual(liveShape.tabs.map(item => item.title), ['All','Category','Other group']);
assert.equal(liveShape.tabs[0].group, liveShape.tabs[1].group);
assert.notEqual(liveShape.tabs[0].group, liveShape.tabs[2].group);
assert.deepEqual(liveShape.sorting.map(item => item.title), ['Date 排序']);
assert.deepEqual(liveShape.filters.map(item => item.title), ['Filter A','Filter B']);
assert.notEqual(liveShape.filters[0].group, liveShape.filters[1].group);
assert.equal(liveShape.filters[0].disabled, false);
assert.equal(liveShape.filters[1].disabled, true);
assert.equal(liveShape.unrecognized, 1);
console.log('PASS: public list routes, DOM grouping and web-only actions');

const dirtyScript = fs.readFileSync(path.join(root, 'observe_home_changes.js'), 'utf8');
let mutationCallback, observers = 0;
const relevant = {
  nodeType: 1,
  closest: selector => selector.includes('.tabs'),
  querySelector: () => null
};
const unrelated = {nodeType: 1, closest: () => null, querySelector: () => null};
const observerLocation = {href: 'https://javdb.com/'};
const observerContext = vm.createContext({
  document: {documentElement: {}}, location: observerLocation, window: {},
  MutationObserver: class {
    constructor(callback) { mutationCallback = callback; observers++; }
    observe() {}
  }
});
const pollHome = () => vm.runInContext(dirtyScript, observerContext);
assert.equal(pollHome(), true);
assert.equal(pollHome(), false);
mutationCallback([{target: unrelated, addedNodes: [], removedNodes: []}]);
assert.equal(pollHome(), false);
mutationCallback([{target: unrelated, addedNodes: [relevant], removedNodes: []}]);
assert.equal(pollHome(), true);
assert.equal(pollHome(), false);
observerLocation.href = 'https://javdb.com/?page=2';
assert.equal(pollHome(), true);
assert.equal(observers, 1);
console.log('PASS: homepage snapshots refresh once per relevant mutation batch or URL change');

const sectionAnchor = (title, href) => ({
  textContent:title, getAttribute:key => key === 'href' ? href : null,
  matches:selector => selector.startsWith('a,')
});
const sectionRoot = sectionAnchor('演員', '/actors');
const sectionChild = sectionAnchor('有碼', '/actors/censored');
const wrongChild = sectionAnchor('錯誤分組', '/tags');
const navParent = {matches:() => true, children:[sectionRoot], parentElement:null};
sectionRoot.parentElement = navParent;
sectionChild.parentElement = navParent;
wrongChild.parentElement = navParent;
const groupedNavigation = run('extract_navigation.js', {
  querySelectorAll:() => [sectionRoot, sectionChild, wrongChild]
}, 'https://javdb.com/actors');
assert.deepEqual(groupedNavigation.menu.map(({title,path}) => [title,path]),
  [['演員',[]],['有碼',['演員']]]);
assert.equal(groupedNavigation.links.some(link => link.title === '有碼'), false);
console.log('PASS: collapsible site menu preserves verified parent and child links');

const choiceClasses = names => ({ contains: name => names.includes(name) });
const choice = (title, href, selected) => ({
  textContent: title, classList:choiceClasses(selected?['is-selected']:[]),
  getAttribute:key=>key==='href'?href:null,
  closest:()=>null, matches:selector=>selected && selector.includes('.is-selected')
});
const chosen = choice('Current choice', null, true);
const alternative = choice('Other choice', '/?vft=other', false);
const choiceGroup = {
  parentElement:null, children:[], getAttribute:()=>null, matches:()=>false, closest:()=>null,
  querySelectorAll:selector=>selector==='a[href]'?[alternative]:selector.startsWith('button.is-selected')?[chosen]:[]
};
const selectedFilters = run('extract_filters.js', {
  querySelectorAll:selector=>selector.includes('.filter-panel')?[choiceGroup]:[]
}, 'https://javdb.com/');
assert.ok(selectedFilters.groups[0].links.some(x=>x.title==='Current choice' && x.selected && x.disabled));
assert.ok(selectedFilters.groups[0].links.some(x=>x.title==='Other choice' && !x.selected && !x.disabled));
console.log('PASS: selected button is retained without inventing a clickable action');

const unnamedGroup = (links) => ({
  parentElement:null, children:[], getAttribute:()=>null, closest:()=>null,
  matches:()=>false, querySelectorAll:selector=>selector==='a[href]'?links:[]
});
const groupOne = unnamedGroup([choice('A', '/?status=a&order=old', false), choice('B','/?status=b&order=old',true)]);
const groupTwo = unnamedGroup([choice('C','/?status=b&order=new',false), choice('D','/?status=b&order=old',true)]);
const independent = run('extract_filters.js', {
  querySelectorAll:selector=>selector.includes('.filter-panel')?[groupOne,groupTwo]:[]
}, 'https://javdb.com/?status=b&order=old');
assert.equal(independent.groups.length,2);
assert.notDeepEqual(independent.groups[0].path,independent.groups[1].path);
assert.notEqual(independent.groups[0].id,independent.groups[1].id);
assert.equal(independent.groups[1].links[0].url,'https://javdb.com/?status=b&order=new');
console.log('PASS: independent unnamed controls retain separate group identities and exact target URLs');

// Home DOM: a weekly-recommendation list above the actual "All" list.
// Both use the same card markup; section ownership, not the card class,
// decides whether the card belongs to the primary results.
const listSection = (label, marker = 'movie-list') => ({
  getAttribute:k=>k==='class'?marker:null,
  matches:selector=>selector.includes('.movie-list'),
  children:[], parentElement:null,
  previousElementSibling:label?{matches:selector=>selector.split(',').includes('h2'),tagName:'H2',textContent:label}:null,
  contains:()=>false,
  querySelectorAll:()=>[]
});
const fixtureCard = (root, id) => ({
  ...anchorCard,
  getAttribute:k=>k==='href'?'/v/'+id:null,
  closest:()=>root,
  parentElement:root
});
const weekly = listSection('每週推薦');
const mainList = listSection('全部');
const wCard = fixtureCard(weekly,'fixture-week');
const mainA = fixtureCard(mainList,'fixture-a');
const mainB = fixtureCard(mainList,'fixture-b');
const listDocument = (roots,cards) => ({
  title:'Catalog', querySelector:()=>null,
  querySelectorAll:selector=>selector.startsWith('.movie-list,')?roots:cards
});
const scoped = run('extract_cards.js',listDocument([weekly,mainList],[wCard,mainA,mainB]),'https://javdb.com/');
assert.deepEqual(scoped.items.map(item=>item.url),['https://javdb.com/v/fixture-a','https://javdb.com/v/fixture-b']);
assert.equal(scoped.recommendationCards,1);
assert.equal(scoped.listSections,2);
assert.equal(scoped.listSource,1);
const emptyFiltered = run('extract_cards.js',listDocument([weekly,mainList],[wCard]),'https://javdb.com/?filter=empty');
assert.equal(emptyFiltered.items.length,0,'An empty primary result must not be replaced by recommendations');
const early = listSection('');
const later = listSection('');
const unlabeled = run('extract_cards.js',listDocument([early,later],[fixtureCard(early,'early'),fixtureCard(later,'later')]),'https://javdb.com/');
assert.deepEqual(unlabeled.items.map(item=>item.url),['https://javdb.com/v/later']);
assert.equal(unlabeled.listSource,2);
const weeklyOnly = run('extract_cards.js',listDocument([weekly],[wCard]),'https://javdb.com/');
assert.equal(weeklyOnly.items.length,0);
console.log('PASS: homepage primary results are isolated from weekly recommendations, including empty results');

// A recommendation wrapper immediately before the main list must not lend
// its heading to the main list.
const priorRecommendation = {
  matches:()=>false,
  querySelector:()=>weekly,
  children:[{matches:()=>true,textContent:'每週推薦'}]
};
const mainAfterWrapper = {...listSection(''),previousElementSibling:priorRecommendation};
const wrapperResult = run('extract_cards.js',listDocument([weekly,mainAfterWrapper],
  [wCard,fixtureCard(mainAfterWrapper,'wrapper-main')]),'https://javdb.com/');
assert.deepEqual(wrapperResult.items.map(item=>item.url),['https://javdb.com/v/wrapper-main']);
console.log('PASS: independent preceding recommendation wrapper cannot label the main list');

// Session detection checks site controls, not cookie presence or account data.
const accountFixture = ({logout=false,password=false,login=false}={}) => ({
  querySelector:selector=>selector.includes('input[type="password"]')?(password?{}:null):
    selector.includes('/logout')?(logout?{}:null):selector.includes('header a')?(login?{}:null):null
});
assert.equal(run('detect_account_session.js',accountFixture({logout:true}),'https://javdb.com/'),'signed_in');
assert.equal(run('detect_account_session.js',accountFixture({password:true}),'https://javdb.com/login'),'signed_out');
assert.equal(run('detect_account_session.js',accountFixture({login:true}),'https://javdb.com/'),'signed_out');
assert.equal(run('detect_account_session.js',accountFixture(),'https://javdb.com/'),'unknown');
console.log('PASS: session detection distinguishes authenticated, signed-out and unknown');

// List extraction never reads resource metadata, including embedded links.
const directResource = {getAttribute:k=>k==='data-magnet'?uri:k==='data-filename'?'LTX':null,
  innerText:'copy',parentElement:null};
const withEvidence = {...anchorCard,querySelectorAll:sel=>sel==='a[href]'?[]:[directResource]};
const explicitListing = run('extract_cards.js',{querySelectorAll:()=>[withEvidence],querySelector:()=>null,title:'Fixture'},'https://javdb.com/');
assert.equal(explicitListing.items[0].resources,undefined);
const foreignOwner = {getAttribute:k=>k==='href'?'/v/other':null};
const ambiguousCard = {...anchorCard,querySelectorAll:sel=>sel==='a[href]'?[foreignOwner]:[directResource]};
const ambiguousListing = run('extract_cards.js',{querySelectorAll:()=>[ambiguousCard],querySelector:()=>null,title:'Fixture'},'https://javdb.com/');
assert.equal(ambiguousListing.items[0].resources,undefined);
const duplicateLabels = run('extract_magnets.js',{querySelectorAll:()=>[elem({href:uri},'ordinary'),elem({href:uri},'LTX')]});
assert.equal(duplicateLabels[0].label,'LTX');
console.log('PASS: list resources disabled and detail metadata identity isolation');
