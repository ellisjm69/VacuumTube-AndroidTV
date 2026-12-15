// removes desktop-only rows from the settings overlay.
// The lists come from js/modules.mjs and are inlined at build time (esbuild `define`).
//
// transforms.mjs wraps upstream's settings/schema.js export with filterSchema() and
// settings/pages/features.js with filterPage(), so upstream files stay untouched.

/* global __VT_STRIPPED_SETTINGS_KEYS__, __VT_STRIPPED_SETTINGS_PAGES__ */
const STRIPPED_KEYS = new Set(__VT_STRIPPED_SETTINGS_KEYS__)
const STRIPPED_PAGES = new Set(__VT_STRIPPED_SETTINGS_PAGES__)

function keepRow(row) {
    if (!row) return false;
    if (row.key && STRIPPED_KEYS.has(row.key)) return false;
    if (row.page && STRIPPED_PAGES.has(row.page)) return false;

    return true;
}

//a section is worth showing if something in it is visible and isn't just a notice
function hasContent(rows) {
    return rows.some((row) => !row.hide && row.type !== 'notice');
}

function filterRows(rows) {
    return (rows || []).filter(keepRow);
}

function filterSections(sections) {
    return (sections || [])
        .map((section) => ({ ...section, rows: filterRows(section.rows) }))
        .filter((section) => hasContent(section.rows));
}

function filterSchema(categories) {
    return categories
        .map((category) => ({ ...category, sections: filterSections(category.sections) }))
        .filter((category) => category.sections.length > 0);
}

//pages have rows(config, locale) or sections(config, locale), either may be async
function filterPage(page) {
    const filtered = { ...page }

    if (typeof page.rows === 'function') {
        filtered.rows = async (...args) => filterRows(await page.rows(...args))
    }

    if (typeof page.sections === 'function') {
        filtered.sections = async (...args) => filterSections(await page.sections(...args))
    }

    return filtered;
}

module.exports = {
    filterSchema,
    filterPage,
    filterRows
}
